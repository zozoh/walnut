# at-view — ATEST 报告的本地只读浏览器

把项目 `<root>/report/` 下的报告变成一个可在浏览器里点的页面：

- **报告列表**：`last` 当前报告（显示“当前”，时间用 `yyyy-MM-dd HH:mm:ss`）、
  保存的 `<ts>/` 历史报告、实例、绿/红/blocked、耗时、截图数；原始 ID 在 tooltip；
- **报告详情**：总览、用例表、红灯 diff、趋势、`report.md` 的「建议」、逐例复现命令；
- **用例证据**：截图内联（懒加载，点击看大图）、stdout/stderr/summary 文本预览、
  `result.json`/普通 JSON 结构化树、原始文件下载与复制。

只读：**不执行用例、不连接实例、不修改报告**。它是 `at-report`（JSON → Markdown）
的交互版；数据层直接复用 `at-report.py`，两边的“last / 上一份 / 旧扁平报告”规则只有一套。

## 运行

在**项目根**（`atest.json` 所在目录）执行。推荐用项目里的薄转发：

```powershell
python atest/view.py                  # 打开 http://127.0.0.1:7710/
python atest/view.py --open           # 启动后打开浏览器
python atest/view.py --port 0         # 自动选端口
python atest/view.py --root spec      # 根目录不是 atest 时
```

也可以直接调用共享工具：

```powershell
python ../walnut/bin/at-view/at-view.py --dir .
```

| 参数 | 说明 |
|---|---|
| `--dir DIR` | 项目目录，缺省当前目录；从该目录逐级向上找 `atest.json` |
| `--root NAME` | 覆盖 `atest.json` 的 `root`；须匹配 `^[A-Za-z0-9._-]+$` |
| `--port N` | 监听端口，缺省 `7710`；`0` = 系统自动选 |
| `--open` | 启动后尝试打开默认浏览器 |

- 默认只绑 **`127.0.0.1`**；**不提供 `--host`**，报告与证据不外发。
- 退出码：`0` 正常停止（含 `Ctrl+C`）；`1` 用法错误；`2` 环境不可用
  （缺 `atest.json`、缺 `at-report.py`、端口被占用）。
- 启动时会打印报告目录、份数与地址；Ctrl+C 干净退出。
- `--port` 被占用时不会自动换端口：换 `--port`，或用 `--port 0`。

## 页面与路由

| 路由 | 内容 |
|---|---|
| `/` | 报告列表 + 当前 `last` 详情（桌面）；手机只显示列表 |
| `/r/last` | 当前报告详情（不存在的旧 `<ts>/` 报告仍可访问） |
| `/r/latest` | `/r/last` 的兼容别名；没有 last 时指向最近保存报告 |
| `/r/<run>` | 某次保存报告详情 |
| `/r/<run>/c/<CASE-ID>` | 某例证据页 |
| `/f/<run>/report.json` | 报告 JSON 原文（旧扁平报告也映射到这里） |
| `/f/<run>/report.md` | `at-report` 生成的人读报告（如有） |
| `/f/<run>/actual.json` | `--record` 的 actual（如有） |
| `/f/<run>/<CASE-ID>/<path>` | 证据原文件；`path` 支持 `objects/…` 这类子目录 |
| `/api/runs` | 报告列表 JSON（给以后接 GUI / CI 用） |
| `/static/app.css`、`/static/app.js` | 页面资源；无 CDN、无构建 |

- `?fragment=1` 只返回右栏内容，供桌面分栏做局部刷新；没有 JS 时所有链接
  都是普通整页导航。
- 当前报告在列表卡片和详情标题里显示 `last · yyyy-MM-dd HH:mm:ss`，并带
  「当前」标记、默认选中；保存报告只显示时间。`/r/last` 与 `/r/latest` 都指向它。
- 桌面 ≥960px：左 340px sticky 列表 + 右详情；点列表项用
  `fetch('?fragment=1')` + `history.pushState` 只换右栏，`popstate` 支持后退/前进。
- 手机 <960px：`/` 只显示列表，`/r/<run>` 只显示详情 + “← 返回列表”；
  不做局部刷新。

## JSON 证据与复制

- `result.json` 按 `atlib.emit()` 的约定 `{ok, actual}` 特判：
  - 顶部是 `ok` 徽章（true 绿 / false 红）、文件大小与编码；
  - `actual` 是对象时逐 key 展示：**短字符串/日期/null/bool/数字走一行
    `key: value`**；长字符串/多行字符串（>120 字符或含换行，如 SQL）才用
    「key 标题 + 完整 `<pre>`」代码块，**不截断**；
  - 嵌套对象/数组用一行 `<details><summary>key · object/array · N</summary>`，
    顶层展开、深层折叠；空对象/空数组也是一行；
  - 短字段保持 `key: value` 两列；720px 这类窄屏仍是两列，只有 <480px
    才退化为上下堆叠；
  - 空对象/空数组、数组顶层、标量顶层都能显示；顶层其它键（如 `error`）也显示；
  - 原始 JSON 放在底部默认折叠的 `<details>`，主视图不出现整段 raw `<pre>`；
    展开后同样有「复制源码 / 下载原文件」。
- **时间显示**：run id（`20261202T234452`）、报告 timestamp、result.json 里的
  `2026-09-20 00:00:00.000` / ISO 带 T/时区/毫秒值，统一显示为
  `yyyy-MM-dd HH:mm:ss`；纯日期保留 `yyyy-MM-dd`，原始值放在 `title`。列表卡片标题用格式化 run id，
  meta 只留实例/耗时；详情标题用格式化 run id，报告时间在 meta 区出现一次；
  case 页 run-sub 与趋势上一份链接同样格式化。href、`data-run`、API 的 `run`
  仍是原始 ID；API 另给 `label`。长 SQL/多行字符串不强行解析，保持原文。
- 其它 `.json` 走通用 JSON 树：对象/数组逐项、标量内联、空值/布尔/数字有标记；
  解析失败回退原文 `<pre>`，不会让整页 500。
- 文本证据的「下载原文件」旁有「复制源码」；`result.json` 顶部是「复制 JSON」。
  图片、二进制、读取失败的文件只保留下载，不显示复制。
- 复制按钮是 `<button type="button" class="copy-btn" data-copy-src="/f/…">`，
  由 document 事件委托处理，片段 swap 后仍有效；不写 inline `onclick`。
- JS 取 `data-copy-src` → `arrayBuffer` →（UTF-16 BOM 优先）UTF-8(fatal) →
  GB18030 → UTF-8(replace) 解码 → `navigator.clipboard.writeText`；不可用或失败时用
  `execCommand('copy')` 兜底。按钮文字短暂显示「已复制 / 复制失败」，1.5s 恢复。
- 无 JS 时脚本没有给 `<html>` 加 `js` class，CSS 隐藏 `.copy-btn`；下载链接仍可用。
- `stdout.txt` 仍独立保留（默认折叠），不做与 `result.json` 的内容去重，
  避免丢掉脚本额外输出；重复感靠折叠降低。

## 报告发现

- 当前报告固定是 `<root>/report/last/report.json`；另有 `<root>/report/<ts>/report.json`
  保存报告；旧扁平 `<root>/report/<ts>.json` 仍可读；
- 排除旧版 `latest.json` / `latest.md`（上一代文件，不再合成条目）；
- 没有 `last` 时，`/r/latest` 指向最近一份保存报告；
- 只有 `archive/*.zip` 时列出归档数量，并说明暂不支持在线预览；
- 坏 JSON / 未知 schema：列表里显示“坏报告”行，详情页给原因，不返回 500。

## 安全边界

- 只接受 `GET` / `HEAD`；其他方法 `405`。
- 证据与报告路径 `resolve()` 后必须仍在 `<root>/report/` 内；拒绝 `..`、NUL、
  反斜杠、盘符、逃逸 symlink。
- 所有报告/证据文本经 HTML 转义；SVG、HTML 不内联，按附件下载；
  `X-Content-Type-Options: nosniff`，CSP 只允许同源资源。
- 证据文本按 UTF-8 → UTF-16 BOM → GB18030 → replace 解码；普通文本最多预览
  256KB，JSON 结构视图最多 4MB（保住 SQL 等内容），超出会提示并给原文件下载。
- 不请求外网、不加载 CDN、不写报告目录。

## 依赖与代码位置

- Python 3.10+，**纯标准库**；不装依赖、不做前端构建。
- 数据层：`importlib` 按路径加载同仓库的
  [`bin/at-report/at-report.py`](../at-report/at-report.py)，复用
  `load_config` / `resolve_root` / `scan_runs` / `load_report` / `compute_trend` /
  `counts` / `fmt_duration` / `case_summary` / `repro_command` / `fmt_source`。
- 页面 CSS/JS 内嵌在 `at-view.py` 里，由 `/static/app.css|app.js` 提供。

## 自测

```powershell
python bin/at-view/at-view-selftest.py
```

自测在 `.tmp/at-view-selftest-<pid>/` 造临时项目（last 当前报告、保存报告、
旧扁平、坏报告、空项目、PNG、SVG、GBK、越界路径、结构化 JSON、嵌套/数组/空/标量
JSON、短字段/日期/毫秒/长 SQL、run id 时间、复制按钮），用端口 0 起真实 HTTP
服务，检查列表/详情/用例/JSON 视图/fragment/图片/复制按钮/API/HEAD/POST/404/CSP，
结束后删除临时目录。不访问外网。

## 与 at-report 的分工

| | `at-report` | `at-view` |
|---|---|---|
| 输出 | `report.md` | 浏览器页面 |
| 适合 | 复制、提交、贴到 Issue | 本机浏览、点截图、看证据 |
| 数据 | `report.json` | 同一份 `report.json` |
| 副作用 | 写 Markdown | 只读 |

`report.md` 的「## 建议」由人补充；at-view 会把它抽出来显示，不覆盖、不改写。
