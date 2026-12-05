# bin/ — ATEST 工具（MoonBit 编译产物）

这里放 **ATEST v3** 的三个可执行文件，全部来自 `dev-tools/wn-moon` 的 native release 构建：

| 文件 | 职责 |
|---|---|
| `at-run.exe` | 运行器：JSON 用例 → 断言 → 证据/报告（`atest/report/`） |
| `at-view.exe` | 报告浏览器：三列工作台（case / 步骤 / 详情），本机只读 HTTP |
| `wn-cli.exe` | 客户端：`login / cmd / obj / …`，供 at-run 子进程调用，也可单独用 |

`at-run.exe` 会优先找**同目录**的 `wn-cli.exe`，所以三个文件要放在一起。

## 用法

在项目根（有 `atest/` 的目录）：

```powershell
bin\at-run.exe --url http://127.0.0.1:8080 --se L1-demo-00
bin\at-run.exe --check
bin\at-view.exe --open
```

- 凭据自动登录：`atest/credentials.json`（`{"usr":"demo","passwd":"123456"}`，已 gitignore），
  或 `--usr/--passwd` / `--creds`；
- 详细参数见 `atest/README.md` 与
  `dev-tools/wn-moon/cmd/at-run/README.md`、`.../cmd/at-view/README.md`。

## 怎么更新

```powershell
# 1. 在 dev-tools/wn-moon 构建
cd ..\..\dev-tools\wn-moon
moon build --target native --release

# 2. 复制三个 exe 到 walnut/bin
$src = "_build/native/release/build/cmd"
Copy-Item "$src\at-run\at-run.exe"  ..\..\walnut\bin\at-run.exe  -Force
Copy-Item "$src\at-view\at-view.exe" ..\..\walnut\bin\at-view.exe -Force
Copy-Item "$src\wn-cli\wn-cli.exe"  ..\..\walnut\bin\wn-cli.exe  -Force
```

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
| `at-init-cases` / `at-init-workspace` | 无（手写 `atest/` 骨架即可，参考本仓库 `atest/`） |
| `wn-ping` | 无（用 `curl http://127.0.0.1:8080/a/login_mode` 代替） |

## 约定

- 二进制进版本库，方便其他机器直接用；升级就覆盖三个文件并提交；
- 不再往这里加 Python 工具；
- 报告目录 `atest/report/` 是产物，已在 `.gitignore`。
