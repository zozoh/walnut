#!/usr/bin/env node
/**
 * wn-moon UI 驱动（无状态、一次子命令一次 node 进程）
 *
 * 设计见 doc/adr/0003-ui-driver.md：
 * - `open` 用 child_process.spawn 直接拉起系统 Chrome（detached + --remote-debugging-port），
 *   node 退出后浏览器继续存活；
 * - 其他子命令每次 connectOverCDP → 定位页面 → 执行 → 硬退出（连接随进程结束释放）；
 * - stdout 只有一行 JSON，日志全部走 stderr。
 *
 * 之所以用 process.exit() 而不是 browser.close() 收尾：connectOverCDP 拿到的 browser
 * 没有稳定的「只断连不杀进程」语义，硬退出最确定，且不拖慢每条命令。
 */
import fs from "node:fs";
import http from "node:http";
import net from "node:net";
import os from "node:os";
import path from "node:path";
import { spawn } from "node:child_process";
import { createRequire } from "node:module";
import { fileURLToPath } from "node:url";

const VERSION = "0.1.1";
const EXIT_OK = 0;
const EXIT_ENV = 2;
const EXIT_FAIL = 3;
const DEFAULT_TIMEOUT_MS = 15_000;
const OPEN_TIMEOUT_MS = 30_000;
const MAX_TIMEOUT_MS = 600_000;

const require = createRequire(import.meta.url);
const DRIVER_DIR = path.dirname(fileURLToPath(import.meta.url));

// serve 模式：一个 node 进程承载整个 at-run 的 UI 动作；
// 页面/浏览器/登录会话跨 case 复用，close 命令不再销毁浏览器（run 结束 shutdown 统一清）。
let SERVE = false;
const SERVE_STATE = { handle: null, page: null };
const SERVE_BROWSERS = new Map();

// 懒加载：driver 会被单独拷贝成 at-runtime-ui-driver.mjs，且 version 子命令不需要 playwright。
let chromium = null;

class DriverError extends Error {
  constructor(kind, message) {
    super(message);
    this.kind = kind === "env" ? "env" : "fail";
  }
}

const envErr = (m) => new DriverError("env", m);
const failErr = (m) => new DriverError("fail", m);

// ---------------------------------------------------------------- Playwright 定位

/**
 * Playwright 可能不在 driver 旁边（driver 被单独拷进任意项目的 bin/）。按顺序找：
 *   1. WN_UI_PLAYWRIGHT（目录，里面应有 playwright 包；at-run 从 ui.playwright 注入）；
 *   2. driver 同目录的 node_modules；
 *   3. Node 常规 require。
 */
function playwrightCandidates() {
  const list = [];
  const raw = process.env.WN_UI_PLAYWRIGHT;
  if (typeof raw === "string" && raw.trim()) {
    const dir = path.resolve(raw.trim());
    list.push({
      label: `WN_UI_PLAYWRIGHT=${dir}`,
      module: path.join(dir, "playwright"),
      pkg: path.join(dir, "playwright", "package.json"),
    });
  }
  const local = path.join(DRIVER_DIR, "node_modules");
  list.push({
    label: `driver 同目录 node_modules=${local}`,
    module: path.join(local, "playwright"),
    pkg: path.join(local, "playwright", "package.json"),
  });
  list.push({ label: "常规 require", module: "playwright", pkg: "playwright/package.json" });
  return list;
}

function loadChromium() {
  if (chromium) return chromium;
  const failures = [];
  for (const c of playwrightCandidates()) {
    try {
      const mod = require(c.module);
      if (!mod || typeof mod.chromium?.connectOverCDP !== "function") {
        failures.push(`${c.label}: 模块里没有 chromium`);
        continue;
      }
      chromium = mod.chromium;
      log(`playwright: ${c.label}`);
      return chromium;
    } catch (e) {
      // MODULE_NOT_FOUND 的 message 带 Require stack，压成首行，免得刷屏
      failures.push(`${c.label}: ${short(e).split(" | ")[0]}`);
    }
  }
  log("加载 playwright 失败：");
  for (const f of failures) log(`  - ${f}`);
  throw envErr(
    "Playwright 不可用：找不到 playwright 包。" +
      "修复：cd 到驱动所在目录执行 PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1 npm i playwright，" +
      "或设置 WN_UI_PLAYWRIGHT 指向包含 playwright 的 node_modules 目录（尝试列表见 stderr）",
  );
}

/** 只有要操作浏览器的子命令才加载 playwright；version 不加载。 */
function getChromium() {
  return chromium ?? loadChromium();
}

/** 版本探测和加载走同一套候选目录；读不到就 "?"，不让 version 崩。 */
function playwrightVersion() {
  for (const c of playwrightCandidates()) {
    try {
      const pkg = require(c.pkg);
      if (pkg && typeof pkg.version === "string" && pkg.version) return pkg.version;
    } catch {
      /* 该位置没有 playwright/package.json，试下一个 */
    }
  }
  return "?";
}

// ---------------------------------------------------------------- 输出与日志

/** 日志只走 stderr；stderr 不可用时静默丢弃，绝不影响 stdout 契约。 */
function log(msg) {
  try {
    fs.writeSync(2, `[ui-driver] ${msg}\n`);
  } catch {
    /* ignore */
  }
}

/** stdout 只有一行 JSON，用 writeSync 保证进程退出前落盘。 */
function emit(obj, code) {
  let line;
  try {
    line = JSON.stringify(obj);
  } catch {
    line = '{"ok":false,"error":"结果无法序列化","kind":"fail"}';
    code = EXIT_FAIL;
  }
  try {
    fs.writeSync(1, line + "\n");
  } catch {
    try {
      process.stdout.write(line + "\n");
    } catch {
      /* ignore */
    }
  }
  process.exit(code);
}

/**
 * 把任意错误压成一行、可塞进 JSON 的文案。
 * Playwright 的错误带 ANSI 颜色和多行 Call log，这里去色并只留首行 + 关键等待细节。
 */
function short(e) {
  let msg;
  if (e && typeof e === "object" && typeof e.message === "string") msg = e.message;
  else msg = String(e);
  // eslint-disable-next-line no-control-regex
  msg = msg.replace(/\u001b\[[0-9;]*m/g, "");
  const lines = msg
    .split("\n")
    .map((s) => s.trim())
    .filter(Boolean);
  const head = lines[0] ?? "";
  const details = lines
    .slice(1)
    .filter((l) => l.startsWith("- ") && !l.startsWith("- Call log"))
    .slice(0, 2);
  let out = [head, ...details].join(" | ");
  if (out.length > 400) out = out.slice(0, 400) + "…";
  return out || "(无错误信息)";
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

// ---------------------------------------------------------------- 参数与载荷

function usage() {
  return [
    "wn-moon UI driver " + VERSION,
    "",
    "用法: node driver.mjs <子命令> [--json '<载荷>']",
    "      node driver.mjs <子命令> --json -     # 载荷从 stdin 读（省略 --json 同样从 stdin 读）",
    "",
    "子命令: open goto click fill select read wait shot close version",
    "stdout: 一行 JSON  {ok:true,...} / {ok:false,error,kind}",
    "退出码: 0 成功 / 2 环境不可用 / 3 动作失败",
  ].join("\n");
}

function parseArgv(argv) {
  const parsed = { cmd: null, json: null };
  if (argv.length === 0) return parsed;
  parsed.cmd = argv[0];
  for (let i = 1; i < argv.length; i++) {
    const a = argv[i];
    if (a === "--json") {
      if (i + 1 >= argv.length) throw failErr("--json 缺少值");
      parsed.json = argv[++i];
    } else if (a.startsWith("--json=")) {
      parsed.json = a.slice("--json=".length);
    } else {
      throw failErr(`不认识的参数: ${a}`);
    }
  }
  return parsed;
}

/** 读 stdin（不阻塞：最多等 timeoutMs），用于 at-run 用管道/文件喂载荷。 */
function readStdin(timeoutMs = 1500) {
  if (process.stdin.isTTY) return Promise.resolve("");
  return new Promise((resolve) => {
    let data = "";
    let done = false;
    const finish = () => {
      if (done) return;
      done = true;
      clearTimeout(timer);
      resolve(data);
    };
    const timer = setTimeout(() => {
      try {
        process.stdin.pause();
      } catch {
        /* ignore */
      }
      finish();
    }, timeoutMs);
    try {
      process.stdin.setEncoding("utf8");
    } catch {
      /* ignore */
    }
    process.stdin.on("data", (c) => {
      data += c;
    });
    process.stdin.on("end", finish);
    process.stdin.on("close", finish);
    process.stdin.on("error", finish);
  });
}

async function loadPayload(parsed) {
  let raw = parsed.json;
  if (raw === "-" || raw === null) raw = await readStdin();
  if (!raw || !raw.trim()) return {};
  let obj;
  try {
    obj = JSON.parse(raw);
  } catch (e) {
    throw failErr(`载荷不是合法 JSON: ${short(e)}`);
  }
  if (!obj || typeof obj !== "object" || Array.isArray(obj)) throw failErr("载荷必须是 JSON 对象");
  return obj;
}

function timeoutOf(payload, def) {
  const raw = payload?.timeoutMs;
  if (raw === undefined || raw === null) return def;
  const n = Number(raw);
  if (!Number.isFinite(n) || n <= 0) throw failErr(`timeoutMs 无效: ${String(raw)}`);
  return Math.min(Math.floor(n), MAX_TIMEOUT_MS);
}

const remaining = (deadline) => Math.max(1000, deadline - Date.now());

// ---------------------------------------------------------------- 选择器

function escapeAttr(s) {
  return s.replace(/\\/g, "\\\\").replace(/"/g, '\\"');
}

/** 默认 CSS；`tid:<组件id>` 翻译成 `[data-tid="<id>"]`（为 tijs 预留）。 */
function translateSelector(raw) {
  if (typeof raw !== "string" || !raw.trim()) throw failErr("载荷缺少 select（非空字符串）");
  const s = raw.trim();
  if (s.startsWith("tid:")) {
    const id = s.slice(4).trim();
    if (!id) throw failErr("tid: 后缺少组件 id");
    return `[data-tid="${escapeAttr(id)}"]`;
  }
  return s;
}

// ---------------------------------------------------------------- Chrome 发现

function chromeCandidates() {
  const list = [process.env.WN_UI_CHROME, process.env.CHROME_PATH];
  if (process.platform === "win32") {
    const pf = process.env.ProgramFiles;
    const pf86 = process.env["ProgramFiles(x86)"];
    const lad = process.env.LOCALAPPDATA;
    if (pf) list.push(path.join(pf, "Google", "Chrome", "Application", "chrome.exe"));
    if (pf86) list.push(path.join(pf86, "Google", "Chrome", "Application", "chrome.exe"));
    if (lad) list.push(path.join(lad, "Google", "Chrome", "Application", "chrome.exe"));
  } else if (process.platform === "darwin") {
    list.push("/Applications/Google Chrome.app/Contents/MacOS/Google Chrome");
    list.push("/Applications/Chromium.app/Contents/MacOS/Chromium");
  } else {
    list.push(
      "/usr/bin/google-chrome",
      "/usr/bin/google-chrome-stable",
      "/usr/bin/chromium",
      "/usr/bin/chromium-browser",
    );
  }
  return list.filter((p) => typeof p === "string" && p.trim());
}

function findChrome() {
  for (const c of chromeCandidates()) {
    try {
      if (fs.existsSync(c) && fs.statSync(c).isFile()) return c;
    } catch {
      /* ignore */
    }
  }
  return null;
}

// ---------------------------------------------------------------- 临时 profile

function profileRoot() {
  // Chrome 对相对 --user-data-dir 直接 exit 21；这里统一解析成绝对路径。
  const base = path.resolve(process.env.WN_UI_TMP || path.join(os.tmpdir(), "wn-moon-ui"));
  fs.mkdirSync(base, { recursive: true });
  return base;
}

function newProfileDir(port) {
  const rand = Math.random().toString(36).slice(2, 8);
  const dir = path.join(profileRoot(), `ui-${port}-${rand}`);
  fs.mkdirSync(dir, { recursive: true });
  return dir;
}

/** 只允许删我们自己造的 `ui-<port>-*` 目录，拒绝 handle 里塞进来的任意路径。 */
function insideProfileRoot(dir) {
  try {
    const root = profileRoot();
    const abs = path.resolve(dir);
    const rel = path.relative(root, abs);
    if (!rel || rel.startsWith("..") || path.isAbsolute(rel)) return false;
    return path.basename(abs).startsWith("ui-");
  } catch {
    return false;
  }
}

function portOf(endpoint) {
  try {
    const u = new URL(endpoint);
    return u.port ? Number(u.port) : null;
  } catch {
    return null;
  }
}

/** handle 里没带 userDataDir 时按端口回扫临时目录。 */
function resolveProfileDir(h) {
  if (h.userDataDir && insideProfileRoot(h.userDataDir)) return path.resolve(h.userDataDir);
  const port = portOf(h.endpoint);
  if (!port) return null;
  try {
    const root = profileRoot();
    const hit = fs.readdirSync(root).find((n) => n.startsWith(`ui-${port}-`));
    if (hit) return path.join(root, hit);
  } catch {
    /* ignore */
  }
  return null;
}

function cleanProfile(dir) {
  if (!dir || !insideProfileRoot(dir)) return false;
  const abs = path.resolve(dir);
  try {
    fs.rmSync(abs, { recursive: true, force: true, maxRetries: 10, retryDelay: 100 });
  } catch (e) {
    log(`清理 profile 失败: ${short(e)}`);
  }
  return !fs.existsSync(abs);
}

// ---------------------------------------------------------------- 进程工具

function isAlive(pid) {
  if (!Number.isInteger(pid) || pid <= 0) return false;
  try {
    process.kill(pid, 0);
    return true;
  } catch (e) {
    return e && e.code === "EPERM";
  }
}

function killQuiet(pid, signal) {
  try {
    process.kill(pid, signal);
    return true;
  } catch {
    return false;
  }
}

async function waitPidExit(pid, ms) {
  if (!isAlive(pid)) return true;
  const end = Date.now() + ms;
  while (Date.now() < end) {
    await sleep(100);
    if (!isAlive(pid)) return true;
  }
  return !isAlive(pid);
}

async function freePort() {
  const srv = net.createServer();
  await new Promise((res, rej) => {
    srv.once("error", rej);
    srv.listen(0, "127.0.0.1", res);
  });
  const port = srv.address().port;
  await new Promise((r) => srv.close(r));
  return port;
}

// ---------------------------------------------------------------- CDP

async function connectCdp(endpoint, timeoutMs) {
  if (SERVE) {
    const cached = SERVE_BROWSERS.get(endpoint);
    if (cached && cached.isConnected?.()) return cached;
  }
  // Chrome 打印 DevTools 端口之后还要一小会儿才真正接受 WS 连接，
  // 在受限环境下这个窗口更明显；最多重试 5 次。
  let last = null;
  for (let i = 0; i < 5; i++) {
    try {
      const browser = await getChromium().connectOverCDP(endpoint, { timeout: Math.max(1000, Math.floor(timeoutMs)) });
      if (SERVE) SERVE_BROWSERS.set(endpoint, browser);
      return browser;
    } catch (e) {
      last = e;
      log(`connectOverCDP 第 ${i + 1} 次失败: ${short(e)}`);
      await new Promise((r) => setTimeout(r, 400));
    }
  }
  throw envErr(`connectOverCDP 失败: ${endpoint}: ${short(last)}`);
}

async function targetIdOf(ctx, page) {
  const session = await ctx.newCDPSession(page);
  try {
    const { targetInfo } = await session.send("Target.getTargetInfo");
    return targetInfo?.targetId ?? null;
  } finally {
    try {
      await session.detach();
    } catch {
      /* ignore */
    }
  }
}

/** 按 targetId 找页面；找不到就用第一个 page；一个都没有就新建。 */
async function findPage(browser, targetId) {
  const contexts = browser.contexts();
  const pages = contexts.flatMap((c) => c.pages()).map((pg) => ({ ctx: pg.context(), pg }));
  if (targetId) {
    for (const { ctx, pg } of pages) {
      try {
        if ((await targetIdOf(ctx, pg)) === targetId) return pg;
      } catch {
        /* 页面可能正在关闭 */
      }
    }
    if (pages.length) log(`未找到 targetId=${targetId}，回退到第一个页面`);
  }
  if (pages.length) return pages[0].pg;
  const ctx = contexts[0] ?? (await browser.newContext());
  return await ctx.newPage();
}

async function pageInfo(page) {
  let url = "";
  let title = "";
  try {
    url = page.url();
  } catch {
    /* ignore */
  }
  try {
    title = await page.title();
  } catch {
    /* ignore */
  }
  return { url, title };
}

// ---------------------------------------------------------------- 载荷字段

/**
 * 兼容三种写法：
 * 1. {handle:{...}}（推荐）；
 * 2. {handle:"{\"endpoint\":…}"}（MoonBit 侧把 handle 当字符串存）；
 * 3. endpoint/targetId/pid 平铺在顶层（ADR-0003 的示例）。
 */
function handleOf(payload) {
  let raw = payload?.handle;
  if (typeof raw === "string") {
    try {
      raw = JSON.parse(raw);
    } catch {
      throw failErr("handle 是字符串但不是合法 JSON");
    }
  }
  const h = raw && typeof raw === "object" ? raw : payload ?? {};
  const endpoint = h.endpoint ?? payload.endpoint;
  if (typeof endpoint !== "string" || !endpoint) {
    throw failErr("载荷缺少 handle.endpoint（open 返回的 handle 原样传入）");
  }
  const pidRaw = h.pid ?? payload.pid;
  const pid = Number.isInteger(pidRaw) && pidRaw > 0 ? pidRaw : null;
  // viewport 存进 handle：CDP 的 metrics override 随连接消失，每条命令都要重设
  let viewport = null;
  const vpRaw = h.viewport ?? payload.viewport;
  if (vpRaw && typeof vpRaw === "object") {
    const w = Number(vpRaw.width);
    const hh = Number(vpRaw.height);
    if (Number.isFinite(w) && Number.isFinite(hh) && w > 0 && hh > 0) {
      viewport = { width: Math.floor(w), height: Math.floor(hh) };
    }
  }
  return {
    endpoint,
    targetId: typeof h.targetId === "string" ? h.targetId : null,
    pid,
    userDataDir: typeof h.userDataDir === "string" ? h.userDataDir : null,
    viewport,
  };
}

function normalizeViewport(v) {
  if (v === undefined || v === null) return null;
  if (typeof v !== "object" || Array.isArray(v)) throw failErr("viewport 必须是 {width,height}");
  const w = Number(v.width);
  const h = Number(v.height);
  if (!Number.isFinite(w) || !Number.isFinite(h) || w < 1 || h < 1) {
    throw failErr("viewport.width/height 必须是正数");
  }
  return { width: Math.floor(w), height: Math.floor(h) };
}

// ---------------------------------------------------------------- 通用流程

/** 连上浏览器 → 定位页面 → 执行 fn；连接/定位失败算 env，动作失败算 fail。 */
async function withPage(payload, defaultTimeoutMs, fn) {
  const limit = timeoutOf(payload, defaultTimeoutMs);
  const deadline = Date.now() + limit;
  const h = handleOf(payload);
  const browser = await connectCdp(h.endpoint, remaining(deadline));
  const page = await findPage(browser, h.targetId);
  const timeout = remaining(deadline);
  page.setDefaultTimeout(timeout);
  if (h.viewport) {
    // Emulation 的 override 不跨连接，必须每条命令重设一次，否则截图/布局会回到窗口大小
    try {
      await page.setViewportSize(h.viewport);
    } catch (e) {
      log(`setViewportSize 失败（忽略）: ${short(e)}`);
    }
  }
  try {
    return await fn(page, timeout);
  } catch (e) {
    if (e instanceof DriverError) throw e;
    throw failErr(short(e));
  }
}

async function gotoPage(page, url, timeout, waitUntil) {
  if (SERVE) {
    let sameOrigin = false;
    try {
      sameOrigin = new URL(page.url()).origin === new URL(url).origin;
    } catch {
      sameOrigin = false;
    }
    if (sameOrigin && page.url() && page.url() !== "about:blank") {
      // 同源 SPA 路由：不重新加载整个前端，省掉 Vite dev 全量模块加载。
      await page.evaluate(async (u) => {
        history.pushState({}, "", u);
        window.dispatchEvent(new PopStateEvent("popstate", { state: history.state }));
        await new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r)));
      }, url);
      return { status: () => 200 };
    }
  }
  try {
    return await page.goto(url, { waitUntil: waitUntil || "load", timeout });
  } catch (e) {
    throw failErr(`goto 失败: ${url}: ${short(e)}`);
  }
}

// ---------------------------------------------------------------- 子命令

async function cmdOpen(payload) {
  const limit = timeoutOf(payload, OPEN_TIMEOUT_MS);
  const deadline = Date.now() + limit;
  const headless = payload.headless !== false;
  const vp = normalizeViewport(payload.viewport);

  const chrome = findChrome();
  if (!chrome) throw envErr(`找不到 Chrome（可设 WN_UI_CHROME 指定）: ${chromeCandidates().join(", ")}`);

  const port = await freePort();
  const endpoint = `http://127.0.0.1:${port}`;
  const profileDir = newProfileDir(port);

  const args = [
    `--remote-debugging-port=${port}`,
    "--remote-debugging-address=127.0.0.1",
    `--user-data-dir=${profileDir}`,
    "--no-first-run",
    "--no-default-browser-check",
    "--disable-default-apps",
    "--disable-extensions",
    "--disable-sync",
    "--disable-background-networking",
    "--disable-backgrounding-occluded-windows",
    "--disable-renderer-backgrounding",
    "--disable-background-timer-throttling",
    "--disable-component-update",
    "--mute-audio",
    "--hide-scrollbars",
    "--remote-allow-origins=*",
  ];
  if (headless) args.unshift(process.env.WN_UI_HEADLESS_FLAG || "--headless=new");
  // 受限环境（父进程在 Job 里 / 沙箱环境）里 Chrome 沙箱起不来，会静默退出。
  args.push("--no-sandbox", "--disable-gpu", "--disable-dev-shm-usage");
  if (vp) args.push(`--window-size=${vp.width},${vp.height}`);
  args.push("about:blank");

  log(`Chrome: ${chrome}`);
  log(`endpoint=${endpoint} headless=${headless} profile=${profileDir}`);

  let child = null;
  let pid = null;
  // Chrome 退出码 21 = user-data-dir 非法（相对路径）或 profile 被占用；留给 waitForEndpoint 快速失败
  const chromeState = { exit: null };
  try {
    // stdio:'ignore' + detached：DSH 沙箱里 pipe 会 EPERM，detached 让 Chrome 脱离 node 生命周期
    try {
      const chromeLog = process.env.WN_UI_CHROME_LOG;
      const chromeStdio = chromeLog
        ? ["ignore", fs.openSync(chromeLog + ".out", "w"), fs.openSync(chromeLog + ".err", "w")]
        : "ignore";
      child = spawn(chrome, args, { detached: true, stdio: chromeStdio, windowsHide: headless });
      child.on("exit", (code, signal) => {
        chromeState.exit = { code, signal };
        log(`Chrome 退出 code=${code} signal=${signal}`);
        if (code === 21) {
          log(
            "Chrome 退出码 21：--user-data-dir 必须是绝对路径，且 profile 不能被其它 Chrome 进程占用" +
              `（当前 profile=${profileDir}）`,
          );
        }
      });
      child.on("error", (e) => log(`Chrome spawn 错误: ${e.message}`));
    } catch (e) {
      throw envErr(`Chrome 启动失败: ${short(e)}`);
    }
    await new Promise((res, rej) => {
      const onError = (e) => rej(envErr(`Chrome 启动失败: ${short(e)}`));
      child.once("error", onError);
      child.once("spawn", () => {
        child.removeListener("error", onError);
        res();
      });
    });
    child.unref();
    pid = child.pid;
    log(`Chrome pid=${pid}`);

    await waitForEndpoint(endpoint, deadline, pid, chromeState);
    const browser = await connectCdp(endpoint, remaining(deadline));
    const ctx = browser.contexts()[0] ?? (await browser.newContext());
    const page = await ctx.newPage();
    const targetId = await targetIdOf(ctx, page);
    if (!targetId) throw envErr("拿不到 targetId（CDP Target.getTargetInfo 为空）");
    page.setDefaultTimeout(remaining(deadline));

    if (vp) {
      try {
        await page.setViewportSize(vp);
      } catch (e) {
        log(`setViewportSize 失败（忽略，靠 --window-size 兜底）: ${short(e)}`);
      }
    }
    if (payload.url !== undefined && payload.url !== null) {
      await gotoPage(page, String(payload.url), remaining(deadline), payload.waitUntil);
    }

    const info = await pageInfo(page);
    return {
      ok: true,
      handle: { pid, endpoint, targetId, userDataDir: profileDir, ...(vp ? { viewport: vp } : {}) },
      ...info,
    };
  } catch (e) {
    // open 失败不留垃圾
    if (pid) {
      killQuiet(pid, "SIGTERM");
      await waitPidExit(pid, 1500);
      if (isAlive(pid)) killQuiet(pid, "SIGKILL");
      await waitPidExit(pid, 1000);
    }
    cleanProfile(profileDir);
    throw e instanceof DriverError ? e : envErr(short(e));
  }
}

async function waitForEndpoint(endpoint, deadline, pid, chromeState) {
  let last = "";
  while (Date.now() < deadline) {
    if (chromeState?.exit?.code === 21) {
      throw envErr(
        "Chrome 退出码 21：--user-data-dir 必须是绝对路径，且 profile 不能被其它 Chrome 进程占用" +
          `（endpoint=${endpoint}）`,
      );
    }
    if (pid && !isAlive(pid)) {
      // 有些宿主（例如被 Job 对象包裹时）会先返回一个已退出的启动器 pid，
      // 但真正的浏览器进程还在；继续轮询端点，只有整体超时才失败。
      log(`启动器 pid=${pid} 已退出，继续等 DevTools 端点`);
      pid = 0;
    }
    try {
      const res = await fetch(`${endpoint}/json/version`, { signal: AbortSignal.timeout(1000) });
      if (res.ok) {
        const j = await res.json();
        log(`DevTools 就绪: ${j.Browser ?? "unknown"}`);
        return j;
      }
      last = `HTTP ${res.status}`;
    } catch (e) {
      last = short(e);
    }
    await sleep(100);
  }
  throw envErr(`DevTools 端口未就绪: ${endpoint}（${last || "超时"}）`);
}

async function cmdGoto(payload) {
  return withPage(payload, DEFAULT_TIMEOUT_MS, async (page, timeout) => {
    if (typeof payload.url !== "string" || !payload.url) throw failErr("载荷缺少 url（字符串）");
    const resp = await gotoPage(page, payload.url, timeout, payload.waitUntil);
    const info = await pageInfo(page);
    return { ok: true, ...info, status: resp ? resp.status() : null };
  });
}

async function cmdClick(payload) {
  return withPage(payload, DEFAULT_TIMEOUT_MS, async (page, timeout) => {
    const sel = translateSelector(payload.select);
    const loc = page.locator(sel).first();
    await loc.waitFor({ state: "visible", timeout });
    // 用 DOM click：CDP attach 到系统 Chrome（headless=new）时 Input.dispatchMouseEvent 可能被丢弃，
    // 小目标（自定义 checkbox）点不中、大按钮却能“碰巧”命中。DOM click 对 SPA 的 @click 处理器稳定。
    await loc.evaluate((el) => {
      el.scrollIntoView({ block: "center", inline: "center" });
      // 完整鼠标序列：ti 的下拉/菜单在 mousedown 上打开，只 click 不够；
      // 同时绕过 bar-mask 之类覆盖层（CDP attach 时真实鼠标可能被丢弃）。
      const opts = { bubbles: true, cancelable: true, view: window, button: 0 };
      el.dispatchEvent(new MouseEvent("mousedown", opts));
      el.dispatchEvent(new MouseEvent("mouseup", opts));
      el.click();
    });
    return { ok: true, clicked: true, ...(await pageInfo(page)) };
  });
}

async function cmdMenu(payload) {
  return withPage(payload, DEFAULT_TIMEOUT_MS, async (page, timeout) => {
    const trigger = translateSelector(payload.trigger);
    const item = translateSelector(payload.item);
    const seq = (el) => {
      el.scrollIntoView({ block: "center", inline: "center" });
      const opts = { bubbles: true, cancelable: true, view: window, button: 0 };
      el.dispatchEvent(new MouseEvent("mousedown", opts));
      el.dispatchEvent(new MouseEvent("mouseup", opts));
      el.click();
    };
    // 菜单是瞬态的：打开它的进程一退出，下拉就关了；所以 trigger+item 必须在同一次连接里点。
    await page.locator(trigger).first().evaluate(seq);
    const loc = page.locator(item).first();
    await loc.waitFor({ state: "visible", timeout });
    await loc.evaluate(seq);
    return { ok: true, clicked: true, ...(await pageInfo(page)) };
  });
}

async function cmdFill(payload) {
  return withPage(payload, DEFAULT_TIMEOUT_MS, async (page, timeout) => {
    const sel = translateSelector(payload.select);
    if (payload.value === undefined || payload.value === null) throw failErr("载荷缺少 value");
    const value = String(payload.value);
    const loc = page.locator(sel).first();
    await loc.fill(value, { timeout });
    // 有些 tijs 表单只在 change/blur 时提交 v-model；只 input 会让 Prompt 读到空值。
    await loc.evaluate((el) => {
      el.dispatchEvent(new Event("input", { bubbles: true }));
      el.dispatchEvent(new Event("change", { bubbles: true }));
      el.blur();
    });
    return { ok: true, filled: true, value, ...(await pageInfo(page)) };
  });
}

async function cmdSelect(payload) {
  return withPage(payload, DEFAULT_TIMEOUT_MS, async (page, timeout) => {
    const sel = translateSelector(payload.select);
    const v = payload.value;
    if (v === undefined || v === null) throw failErr("载荷缺少 value（字符串或字符串数组）");
    const arg = Array.isArray(v) ? v.map(String) : String(v);
    await page.locator(sel).first().selectOption(arg, { timeout });
    const picked = await page
      .locator(sel)
      .first()
      .evaluate((el) =>
        el && el.selectedOptions ? Array.from(el.selectedOptions).map((o) => o.value) : [el?.value ?? ""],
      );
    const value = picked.length <= 1 ? picked[0] ?? "" : picked;
    return { ok: true, selected: true, value, ...(await pageInfo(page)) };
  });
}

const RESERVED_AS = new Set(["ok", "kind", "error", "url", "title"]);

async function cmdRead(payload) {
  return withPage(payload, DEFAULT_TIMEOUT_MS, async (page, timeout) => {
    const sel = translateSelector(payload.select);
    const as = payload.as === undefined || payload.as === null ? "text" : String(payload.as);
    if (!as) throw failErr("as 不能是空字符串");
    if (RESERVED_AS.has(as)) throw failErr(`as 不能占用保留字段: ${as}`);

    const loc = page.locator(sel).first();
    const attr = payload.attr === undefined || payload.attr === null ? null : String(payload.attr);
    let value;
    if (attr === null || attr === "") {
      value = (await loc.textContent({ timeout })) ?? "";
    } else {
      const got = await loc.getAttribute(attr, { timeout });
      if (got === null) log(`属性 ${attr} 不存在，按空字符串返回`);
      value = got === null ? "" : got;
    }
    const info = await pageInfo(page);
    return { ...info, ok: true, [as]: value };
  });
}

const WAIT_STATES = new Set(["visible", "attached", "detached", "hidden"]);

async function cmdWait(payload) {
  return withPage(payload, DEFAULT_TIMEOUT_MS, async (page, timeout) => {
    const sel = translateSelector(payload.select);
    const state = payload.state === undefined || payload.state === null ? "visible" : String(payload.state);
    if (!WAIT_STATES.has(state)) throw failErr(`state 只能是 ${[...WAIT_STATES].join("|")}: ${state}`);
    await page.locator(sel).first().waitFor({ state, timeout });
    return { ok: true, ready: true, state, ...(await pageInfo(page)) };
  });
}

async function cmdShot(payload) {
  return withPage(payload, DEFAULT_TIMEOUT_MS, async (page, timeout) => {
    if (typeof payload.out !== "string" || !payload.out) throw failErr("载荷缺少 out（文件路径）");
    const abs = path.resolve(process.cwd(), payload.out);
    fs.mkdirSync(path.dirname(abs), { recursive: true });
    await page.screenshot({ path: abs, fullPage: payload.fullPage === true, timeout });
    const bytes = fs.statSync(abs).size;
    return { ok: true, path: abs, bytes, ...(await pageInfo(page)) };
  });
}

async function cmdClose(payload) {
  const limit = timeoutOf(payload, DEFAULT_TIMEOUT_MS);
  const deadline = Date.now() + limit;
  const h = handleOf(payload);
  let pageClosed = false;
  let cdpOk = false;

  // 1) 先走 CDP：关页面 → 关浏览器；连不上说明浏览器已经没了，继续兜底
  try {
    const browser = await connectCdp(h.endpoint, Math.min(3000, remaining(deadline)));
    cdpOk = true;
    try {
      const pg = await findPage(browser, h.targetId);
      await pg.close({ runBeforeUnload: false });
      pageClosed = true;
    } catch (e) {
      log(`关页面失败（继续）: ${short(e)}`);
    }
    try {
      const bs = await browser.newBrowserCDPSession();
      await bs.send("Browser.close");
    } catch (e) {
      log(`Browser.close 失败（继续）: ${short(e)}`);
    }
    try {
      await Promise.race([browser.close(), sleep(1500)]);
    } catch (e) {
      log(`browser.close 失败（忽略）: ${short(e)}`);
    }
  } catch (e) {
    log(`CDP 不可用（浏览器可能已退出）: ${short(e)}`);
  }

  // 2) 等进程退出；不行就 kill 兜底
  const pid = h.pid;
  let exited = pid ? await waitPidExit(pid, cdpOk ? 2000 : 500) : null;
  let killed = false;
  if (pid && !exited) {
    log(`pid ${pid} 仍存活，SIGTERM`);
    killed = killQuiet(pid, "SIGTERM");
    exited = await waitPidExit(pid, 3000);
    if (!exited) {
      log(`pid ${pid} 仍在，SIGKILL`);
      killed = killQuiet(pid, "SIGKILL") || killed;
      exited = await waitPidExit(pid, 2000);
    }
  }

  // 3) 清理临时 profile
  const profileDir = resolveProfileDir(h);
  const cleaned = cleanProfile(profileDir);

  if (pid && exited === false) {
    throw envErr(`pid ${pid} 杀不掉（pageClosed=${pageClosed}, cleaned=${cleaned}）`);
  }
  return { ok: true, closed: true, pid, pageClosed, killed, exited, cleaned, userDataDir: profileDir };
}

async function cmdVersion() {
  const pwVersion = playwrightVersion();
  const chrome = findChrome();
  return {
    ok: true,
    driver: VERSION,
    node: process.version,
    playwright: pwVersion,
    chrome,
    chromeFound: Boolean(chrome),
    profileRoot: profileRoot(),
    platform: process.platform,
  };
}

// ---------------------------------------------------------------- serve 模式

async function serverOpen(payload) {
  if (SERVE_STATE.handle && SERVE_STATE.page && !SERVE_STATE.page.isClosed()) {
    const page = SERVE_STATE.page;
    const limit = timeoutOf(payload, OPEN_TIMEOUT_MS);
    const deadline = Date.now() + limit;
    const vp = normalizeViewport(payload.viewport);
    if (vp) {
      try {
        await page.setViewportSize(vp);
      } catch (e) {
        log(`setViewportSize 失败（忽略）: ${short(e)}`);
      }
    }
    if (payload.url !== undefined && payload.url !== null) {
      await gotoPage(page, String(payload.url), remaining(deadline), payload.waitUntil);
    }
    const info = await pageInfo(page);
    return { ok: true, handle: SERVE_STATE.handle, reused: true, ...info };
  }
  const result = await cmdOpen(payload);
  SERVE_STATE.handle = result.handle;
  try {
    const browser = await connectCdp(result.handle.endpoint, 5000);
    SERVE_STATE.page = await findPage(browser, result.handle.targetId);
  } catch (e) {
    log(`记录 serve 页面失败（忽略）: ${short(e)}`);
  }
  return result;
}

async function serverShutdown() {
  const h = SERVE_STATE.handle;
  SERVE_STATE.handle = null;
  SERVE_STATE.page = null;
  if (h) {
    try {
      await cmdClose({ handle: h });
    } catch (e) {
      log(`shutdown 关闭浏览器失败: ${short(e)}`);
    }
  }
  for (const browser of SERVE_BROWSERS.values()) {
    try {
      await browser.close();
    } catch {
      /* ignore */
    }
  }
  SERVE_BROWSERS.clear();
  return { ok: true, closed: true };
}

function startServer(payload) {
  const port = Number(payload?.port ?? 0);
  const server = http.createServer((req, res) => {
    let raw = "";
    req.on("data", (c) => {
      raw += c;
    });
    req.on("end", async () => {
      let body;
      try {
        body = JSON.parse(raw || "{}");
      } catch (e) {
        res.writeHead(400, { "Content-Type": "application/json" });
        res.end(JSON.stringify({ ok: false, error: `载荷不是合法 JSON: ${short(e)}`, kind: "fail" }));
        return;
      }
      const op = body?.op;
      const p = body?.payload && typeof body.payload === "object" ? body.payload : {};
      try {
        let result;
        if (op === "close") {
          const h = SERVE_STATE.handle;
          result = {
            ok: true,
            closed: true,
            reused: true,
            pid: h?.pid ?? null,
            pageClosed: false,
            killed: false,
            exited: null,
            cleaned: false,
            userDataDir: h?.userDataDir ?? null,
          };
        } else if (op === "shutdown") {
          result = await serverShutdown();
          res.writeHead(200, { "Content-Type": "application/json" });
          res.end(JSON.stringify(result));
          server.close(() => {});
          setTimeout(() => process.exit(0), 100);
          return;
        } else if (op === "open") {
          result = await serverOpen(p);
        } else {
          const handler = COMMANDS[op];
          if (!handler) throw failErr(`未知子命令: ${op}`);
          result = await handler(p);
        }
        res.writeHead(200, { "Content-Type": "application/json" });
        res.end(JSON.stringify({ ...result, ok: true }));
      } catch (e) {
        const kind = e instanceof DriverError ? e.kind : "fail";
        res.writeHead(200, { "Content-Type": "application/json" });
        res.end(JSON.stringify({ ok: false, error: short(e), kind }));
      }
    });
  });
  server.on("error", (e) => {
    log(`serve server 错误: ${short(e)}`);
    process.exit(EXIT_ENV);
  });
  server.listen(port, "127.0.0.1", () => {
    const addr = server.address();
    const line = JSON.stringify({ ok: true, port: addr.port, pid: process.pid });
    try {
      fs.writeSync(1, line + "\n");
    } catch {
      /* ignore */
    }
    log(`serve listening 127.0.0.1:${addr.port} pid=${process.pid}`);
  });
}

const COMMANDS = {
  open: cmdOpen,
  goto: cmdGoto,
  click: cmdClick,
  menu: cmdMenu,
  fill: cmdFill,
  select: cmdSelect,
  read: cmdRead,
  wait: cmdWait,
  shot: cmdShot,
  close: cmdClose,
  version: cmdVersion,
};

// ---------------------------------------------------------------- 入口

async function main() {
  const argv = process.argv.slice(2);
  if (argv.length === 0 || argv[0] === "-h" || argv[0] === "--help") {
    log(usage());
    emit({ ok: false, error: "缺少子命令（可用: " + Object.keys(COMMANDS).join(" ") + "）", kind: "fail" }, EXIT_FAIL);
  }

  const parsed = parseArgv(argv);
  if (parsed.cmd === "serve") {
    SERVE = true;
    const payload = await loadPayload(parsed);
    startServer(payload);
    return;
  }
  const handler = COMMANDS[parsed.cmd];
  if (!handler) {
    throw failErr(`未知子命令: ${parsed.cmd}（可用: ${Object.keys(COMMANDS).join(" ")}）`);
  }
  // 先把 Playwright 找齐再读载荷：缺依赖要稳定给 env(2)，而不是白等 stdin。
  if (parsed.cmd !== "version") getChromium();
  const payload = await loadPayload(parsed);
  const limit = timeoutOf(payload, parsed.cmd === "open" ? OPEN_TIMEOUT_MS : DEFAULT_TIMEOUT_MS);

  // 进程级看门狗：Playwright 卡死时也能给出确定结论
  const watchdog = setTimeout(() => {
    emit({ ok: false, error: `命令超时（${limit}ms 未完成）`, kind: "env" }, EXIT_ENV);
  }, limit + 2000);
  watchdog.unref?.();

  const result = await handler(payload);
  clearTimeout(watchdog);
  emit({ ...result, ok: true }, EXIT_OK);
}

main().catch((e) => {
  const kind = e instanceof DriverError ? e.kind : "fail";
  const msg = short(e);
  log(`失败(${kind}): ${msg}`);
  emit({ ok: false, error: msg, kind }, kind === "env" ? EXIT_ENV : EXIT_FAIL);
});
