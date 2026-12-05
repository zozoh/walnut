# ATEST —— Walnut 集成验收

用例是 **JSON**（`atest-case/1`），一条用例 = 前置夹具 + 若干 step + 可选收尾；
step 是一个标准动作 + 若干断言。设计见
[dev-tools/wn-moon/doc/adr](../../dev-tools/wn-moon/doc/adr/README.md)。

> 现状：11 条用例（cmd_o 5 / regapi 4 / jsbin 2）。
> 旧的 md 用例 + Python 脚本 + baseline 已迁移删除，历史在 git（`4bfc7e8bb` 及之前）；
> 迁移前备份在 `.tmp/atest-backup-20261205-234754/`（不入库）。

> **命令找不到？** `wn-cli` / `at-run` / `at-view` 由 `D:\opt\_bin` 提供。
> 确认：`$env:PATH -split ';' -contains 'D:\opt\_bin'`；
> 临时补：`$env:PATH += ';D:\opt\_bin'`；或彻底重开一个终端（PATH 是进程启动时的快照）。

## 跑

先构建 runner（只需一次）：

```powershell
cd dev-tools/wn-moon
moon build --target native
```

直接跑即可（`at-run` 会读 `atest/credentials.json` 自动登录，见下）：

```powershell
at-run --url http://127.0.0.1:8080 --se L1-demo-00
```

凭据（本机文件，已 gitignore）：`atest/credentials.json`

```json
{"usr": "demo", "passwd": "123456"}
```

- 测试域是 `demo`，接口在域内执行，**必须**用 demo 用户（不要用 bunya，否则读不到副作用对象）；
- 想换用户：`at-run --usr <u> --passwd <p>`，或改这份 JSON；
- 手工 login 仍然可用，但不是必须：`wn-cli login --usr demo --passwd 123456 --url http://127.0.0.1:8080 --se L1-demo-00`。

跑（在 walnut 仓库根）：

```powershell
at-run --url http://127.0.0.1:8080 --se L1-demo-00
```

常用参数：

| 参数 | 说明 |
|---|---|
| `--only WN-AT-101,WN-AT-301` | 只跑指定用例 |
| `--check` | 只校验（schema / 动作 / 参数 / contracts），不执行 |
| `--level L2` | 换实例级别（会话名跟着变） |
| `--driver runtime/ui/driver.mjs` | 跑 UI 动作时需要 |

退出码：`0` 全绿 / `1` 有红 / `2` 环境问题。

## 目录

```text
atest/
├── cases/<suite>/CASE-*.json   # 用例（suite 由目录决定）
├── init/<suite>.init           # 夹具模板（app init 语法，@INCLUDE common.init）
└── report/v3/                  # 报告与证据（gitignore，每次覆盖）
```

## 用例怎么写

```json
{
  "schema": "atest-case/1",
  "id": "WN-AT-101",
  "title": "在 atest-lab 下建目录后按路径读回",
  "contracts": ["cmd_o @create", "cmd_o @json"],
  "fixtures": [
    { "action": "std.obj.upload", "args": { "local": "atest/init/common.init", "path": "~/.atest/init/common.init" } },
    { "action": "std.obj.upload", "args": { "local": "atest/init/cmd_o.init", "path": "~/.atest/init/cmd_o.init" } },
    { "action": "std.cmd", "args": { "cmd": "app init -conf ~/.atest/init/cmd_o.init -script off" } }
  ],
  "steps": [
    { "action": "std.cmd", "args": { "cmd": "o @create -p ~/atest-lab -race DIR -upsert '{\"nm\":\"case101-dir\"}'" } },
    {
      "action": "std.cmd",
      "args": { "cmd": "o ~/atest-lab/case101-dir @json -cqn", "parse": "json" },
      "assertions": [
        { "path": "json.nm", "op": "eq", "value": "case101-dir" },
        { "path": "json.race", "op": "eq", "value": "DIR" }
      ]
    }
  ]
}
```

规则：

- **`id` 必须等于文件名主干**；
- **`contracts` 必填**，三种写法：`cmd_<命令族> <命令>`、`/http/path`、`ui:<页面>`；
  且必须被某条 step 覆盖（`--check` 会校验）；
- 一个 step 一个动作；夹具（`fixtures`）失败 → 整条 `blocked`，收尾（`teardown`）失败只警告；
- 变量 `{{name}}`；内置 `{{$caseId}}` `{{$base}}` `{{$level}}` `{{$project}}` `{{$projectUrl}}`；
  `capture` 用 JSON 路径把产出存成变量；`range` 的边界可用 `$t0/$t1`（本 step）或
  `$caseT0/$caseT1`（整条用例的时间窗）；
- 动作表、断言表、证据结构见 [at-run README](../../dev-tools/wn-moon/cmd/at-run/README.md)。

## 夹具

`init/<suite>.init` 就是 `app init` 模板（`@DIR` / `@FILE` / `@API` / `@INCLUDE` …），
与旧 Python 版共用同一份语法。用例的 fixtures 固定三步：

1. `std.obj.upload` 把 `init/common.init` 传到 `~/.atest/init/`；
2. `std.obj.upload` 把 `init/<suite>.init` 传到 `~/.atest/init/`；
3. `std.cmd` 执行 `app init -conf ~/.atest/init/<suite>.init -script off`。

`app init` 幂等：文件已存在且非空时跳过写入，目录/元数据按模板合并。

## 报告与证据

```text
atest/report/v3/
├── report.json                 # 机器读（atest-report/3）
├── report.md                   # 人读：结果表 + 契约覆盖 + 红灯 diff
└── cases/<CASE-ID>/steps/<n>-<action>/result.json
```

`result.json` 里有动作产出、每条断言的 expected/actual、失败原因；
UI 动作失败会补 `shot.png`。

## 与 Python 版的关系

- 本项目**只跑 v3**；`walnut/bin/at-run` 是共享工具，其他项目仍可用，但这里不再调用；
- 旧版期望里的 baseline 已并入用例的 inline 断言（`$caseT0/$caseT1` 对应原来的
  `{"$range": ["$t0","$t1"]}`）；等 v3 有了 `--record`/基线再考虑恢复独立基线。

## 看报告（浏览器）

```powershell
at-view --open          # 在项目根：http://127.0.0.1:7710/
at-view --dir . --port 0
```

页面内容：用例表（id/标题/契约/状态/耗时）、契约覆盖、红灯逐条 expected/actual；
点用例 id 进证据页，可看 `case.json`、每步 `result.json`、stdout/stderr、截图。

- 只读、只绑 `127.0.0.1`，不连实例；
- 报告是 `<root>/report/report.json`（at-run 每次覆盖）；
- 需要 `--render` 时才有 `report.md`，页面也能下载。