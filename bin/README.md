# bin/ — ATEST 工具（MoonBit 编译产物）

这里放 **ATEST v3** 的全部运行产物，来自 `dev-tools/wn-moon` 的 native release 构建。
下面以 Windows 名为例；Linux / macOS 安装为无后缀的 `at-run`、`at-view`、`wn-cli`（本地安装，不入库，已 ignore）：

| 文件 | 职责 |
|---|---|
| `at-run.exe` | 运行器：JSON 用例 → 断言 → 证据/报告（`atest/report/`） |
| `at-view.exe` | 报告浏览器：三列工作台（case / 步骤 / 详情），本机只读 HTTP |
| `wn-cli.exe` | 客户端：`login / cmd / obj / …`，供 at-run 子进程调用，也可单独用 |
| `at-runtime-ui-driver.mjs` | UI 驱动（Node + Playwright）；`at-run` 默认找同目录这一个 |

`at-run` 会优先找**同目录**的 `wn-cli` 与 `at-runtime-ui-driver.mjs`，所以四个文件要放在一起。

## 配置：工作区 `.at/at-config.json`

**唯一配置来源**（旧的 `.at/instances.json`、`.at/credentials.json`、`atest/credentials.json` 已废弃，不再读取）。
`at-run` 从项目目录逐级向上找 `.at/at-config.json`：

```json
{
  "instances": {
    "L1": "http://127.0.0.1:8080",
    "L2": "http://127.0.0.1:7709"
  },
  "projects": {
    "walnut": { "domain": "demo",  "level": "L1", "se": "L1-demo-00" },
    "bunya":  { "domain": "bunya", "level": "L1", "se": "L1-bunya-00" }
  },
  "auth": {
    "demo":  { "usr": "demo",  "passwd": "..." },
    "bunya": { "usr": "bunya", "passwd": "..." }
  },
  "ui": {
    "driver": "D:/.../walnut/bin/at-runtime-ui-driver.mjs",
    "playwright": "D:/.../dev-tools/wn-moon/runtime/ui/node_modules",
    "baseUrl": "http://localhost:5173"
  }
}
```

- `projects` 的键 = 项目目录名；`domain` 决定 `auth` 和默认会话名；
- 凭据也可以临时用 `--usr/--passwd` 覆盖；
- `ui.playwright` 指向包含 `playwright` 包的 `node_modules`（驱动拷到 bin 后不再自带依赖）；
- `ui.baseUrl` 对应 UI 用例里的 `{{$uiBase}}`。

## 用法

在项目根（有 `atest/` 的目录）：

```powershell
bin\at-run.exe                    # 默认 L1 / 本项目配置
bin\at-run.exe --only WN-AT-101
bin\at-run.exe --check
bin\at-view.exe --open
```

不需要再传 `--dir/--url/--se/--level/--driver`；要覆盖时：
`--level L2`、`--url …`、`--se …`、`--config <file>`、`--usr/--passwd`。

## 怎么更新

```powershell
cd ..\..\dev-tools\wn-moon
moon build --target native --release
node scripts\install-at-runtime.mjs --to ..\..\walnut\bin
```

Windows 复制 3 个 `.exe`，Linux / macOS 复制 3 个无后缀可执行文件；再加 `at-runtime-ui-driver.mjs`。脚本不删目标目录其它文件。

构建与测试入口见 `dev-tools/wn-moon/README.md`；不要在这里手改二进制。

## 相对 Python 版的变化

原来的 `bin/at-*` 与 `bin/wn-cli` 是 Python 工具，已整体移除。对应关系：

| 旧（Python） | 新（MoonBit） |
|---|---|
| `at-run` | `at-run.exe`（JSON 用例；`--check/--render/--record/--accept`） |
| `at-view` | `at-view.exe` |
| `wn-cli` | `wn-cli.exe` |
| `at-report` | `at-run.exe --render`（生成 `report.md`） |
| `at-baseline` | `at-run.exe --record` / `--accept`（case 里的 `baseline` 变量） |
| `at-gc` | 无（v3 报告只保留当前一份，不归档） |
| `at-doctor` | 无（错误直接给 exit 2 + 原因） |
| `at-init-cases` / `at-init-workspace` | 无（手写 `atest/` 骨架即可） |
| `wn-ping` | 无（用 `curl http://127.0.0.1:8080/a/login_mode` 代替） |

## 约定

- 四个文件进版本库，方便其他机器直接用；升级用上面的安装脚本覆盖并提交；
- 不再往这里加 Python 工具；
- 报告目录 `atest/report/` 是产物，已在 `.gitignore`。
