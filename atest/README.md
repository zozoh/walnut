# atest — 本项目的集成测试

> 这份文件是写给**人**的：照着做，你在自己的控制台上就能把测试跑起来。
> 智能体的行为守则见 `atest/AGENTS.md`（如果项目里有）与 wn-doc 的 atest 文档。

## 一分钟跑起来

前置条件（只做一次）：

1. **有一个 Walnut 实例在跑**（1 级 = IDE 里启动的，2 级 = 独立启动的）；
2. 在**工作区根的 `.at/` 目录**放一份 `.at/instances.json`，写清级别与端口：

   ```json
   { "L1": { "host": "127.0.0.1", "port": 8080 },
     "L2": { "host": "127.0.0.1", "port": 8090 } }
   ```

3. 确认 `atest.json` 里的 `instance` / `test_domain` 与你的环境一致；
4. **会话（二选一）**

   - **A. 配凭据，自动登录（推荐）**：在工作区根的 `.at/` 建 `credentials.json`（已在 .gitignore；工具从项目目录逐级向上找）：

     ```json
     { "usr": "demo", "passwd": "123456" }
     ```

     之后每次跑测试，工具发现没有会话就自动登录；会话过期会自动删缓存并重建，你什么都不用管。

   - **B. 手工登录一次**：不配凭据文件，就先登录一次，再跑测试：

     ```powershell
     python ../walnut/bin/wn-cli/wn-cli.py --level L1 login --usr demo --passwd 123456
     python atest/run.py
     ```

     会话会被复用；过期时手工再登录一次即可。

日常（在项目根执行）：

```powershell
python atest/run.py
```

跑完看结果：

```powershell
python ../walnut/bin/at-report/at-report.py --dir .
# 打开 atest/report/last/report.md
```

也可以直接在浏览器里浏览报告列表、用例与截图：

```powershell
python atest/view.py --open
# http://127.0.0.1:7710/
```

## 只跑几条

```powershell
python atest/run.py --only CASE-101              # 单条
python atest/run.py --only CASE-101,CASE-103     # 多条（逗号分隔）
python atest/run.py --stop-on-fail               # 遇到第一个红灯就停
```

## 只看格式、不执行

```powershell
python atest/run.py --check
```

适合改完用例先自检：字段缺没缺、`contracts` 是否够具体、期望里有没有易变字段。

## 换实例、重置数据

```powershell
python atest/run.py --instance L2        # 换到 2 级实例（覆盖 atest.json 的 instance）
python atest/run.py --reset              # 整批跑之前先执行 atest/cleanup.py
```

## 结果在哪

| 内容 | 位置 |
|---|---|
| 当前机器可读报告 | `atest/report/last/report.json` |
| 当前人读报告 | `atest/report/last/report.md` |
| 录制数据（`--record`） | `atest/report/last/actual.json`（同时自动保存 `<时间戳>/actual.json`，喂给 `at-baseline`） |
| 当前每例证据 | `atest/report/last/cases/<CASE-ID>/`（stdout、stderr、diff、对象快照） |
| 保存的历史报告 | `atest/report/<时间戳>/`（`--save` / `--record`） |

## 环境依赖

- **Python 3.10+**（`at-run` / `atlib` / `at-init-cases` 均为标准库实现，**没有第三方依赖**）；
- **首次运行不用手工造会话**：配 `.at/credentials.json`（`{"usr":"…","passwd":"…"}`，不进 git）
  就自动登录；不配就先手工登录一次（见上方第 4 步）。缺凭据且没有会话时，
  工具会明确报错并给出 JSON 形状与登录命令。
- 不需要 `pip install` 任何东西；如果你的机器上 `python` 指向 2.x，用 `python3` 或改 PATH；
- 跑测试**不需要** Java / Maven —— 只有构建 Walnut 本身才需要；
- Windows 上建议用 PowerShell；**Git Bash 用户**注意先 `export MSYS2_ARG_CONV_EXCL='*'`，
  否则 `~/path` 这类参数会被 MSYS 改写成 Windows 路径。

检查环境是否就绪：

```powershell
python --version                 # 3.10+
python atest/run.py --check      # 0 错 = 用例格式没问题
```

## 这个目录里有什么

```text
atest/
|-- run.py              总入口（本文件所在目录）
|-- view.py             报告浏览器入口（python atest/view.py）
|-- README.md           本文件
|-- init/               夹具片段（app init 语法，ATESET-15「目录即 suite」）
|   |-- common.init     各 suite 共用：@DIR atest-lab …
|   `-- <suite>.init    入口：@INCLUDE common.init + 本 suite 专属
|-- vars.json           夹具变量（可选；不要放密码）
|-- cases/<suite>/CASE-*.md    用例：人写意图，一例一文件
|-- scripts/<suite>/CASE-*.py  用例脚本：产出 actual
|-- baseline/<CASE-ID>.json 基线：审核者签过的期望值（可移植，不分实例）
|-- expect/<CASE-ID>.json   手写期望（expected: file 时用）
`-- report/             报告与证据（不进 git）
    |-- last/           当前报告（下一次默认 run 覆盖）
    `-- <时间戳>/        --save/--record 的保存快照
```

- **suite 名 = `cases/` 下的目录名**（本仓库：`cmd_o` / `regapi` / `jsbin`），
  与 `init/<suite>.init` 一一对应；用例里**不写** suite 字段，脚本放同名目录。
- 旧布局（单个 `atest.init` + 扁平 `cases/`）仍可用；有 `init/` 才走新逻辑。

## 常见问题

**跑之前报"实例不可用"（退出码 2）**
实例没起、端口不对，或 `.at/instances.json` 没找到。依次确认：实例在跑 → 端口对 → 文件在项目根或工作区根。

**报"缺凭据文件"（退出码 2）**
二选一：建 `.at/credentials.json`（`{"usr":"…","passwd":"…"}`，不进 git），之后工具自动登录；
或者先手工 `wn-cli … login` 一次再跑（会话会被复用）。

**会话失效（401）**
配了凭据文件时，工具会自动删缓存并重建，无需手工处理；没配凭据就先手工再登录一次。

**报"基线缺失 / blocked"**
该用例声明了 `expected: baseline` 但还没建基线。先 `--record` 再 `at-baseline --from`，由**审核者**签发。

**`--check` 报 `baseline-stale`**
用例 md 或**该用例那份夹具**（`init/<suite>.init` 与它 `@INCLUDE` 的片段，
如 `common.init`）改了，基线需要重新审核（不是"随便刷一下"，要人看这个值还对不对）。
改别的 suite 的夹具不会让这些基线变 stale。

**红灯看不懂**
打开 `atest/report/last/cases/<CASE-ID>/summary.txt`（或保存报告的同路径）：里面有一句话结论、diff 前三处、复现命令。

**手工跑 `scripts/*.py` 报 import 错误**
脚本要在 `at-run` 里跑（它注入 `PYTHONPATH` 与 `AT_*` 环境变量）。要手工调试，用
`python atest/run.py --only CASE-101`。

## 更多

- 用例怎么写：`at-init-cases` 模板目录里的 `CASE-001.md` 与 skill 文档；
- 夹具怎么写：`init/common.init` 与 `init/<suite>.init` 顶部注释（语法与 `app init` 一致）；
- 计划与规则：见仓库内的 ATESET 文档。

## v3 用例（MoonBit at-run，迁移中）

`cases/<suite>/CASE-*.json` 是 ATEST v3 的用例，与同名 md **并存**：
Python 版只读 md，MoonBit 版只读 json，互不干扰。迁移进度见 dev-tools Issue #10。

跑 v3（需要在 `dev-tools/wn-moon` 先 `moon build --target native`）：

```powershell
# 注意：regapi/jsbin 的接口在测试域 demo 下执行，必须用 demo 用户的会话
<wn-moon>/_build/native/debug/build/cmd/at-run/at-run.exe --dir walnut `
  --only CASE-101,CASE-102,CASE-201,CASE-301 `
  --url http://127.0.0.1:8080 --session-dir <会话池> --se L1-demo-00
```

- 报告写在 `atest/report/v3/`（**不会**覆盖 Python 版的 `report/last/`）；
- 夹具靠 `std.obj.upload` 把 `init/*.init` 传到 `~/.atest/init/` 再跑 `app init`；
- 接口/副作用对象属于**测试域用户**，用 bunya 会话跑 regapi/jsbin 会读不到对象（Python 版此时记 blocked）。