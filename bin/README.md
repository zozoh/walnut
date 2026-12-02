# bin/ — 智能体自动化测试的公共工具集

这里存放**所有智能体共享**的 Walnut 测试工具。每个工具一个目录
（`<工具名>/<工具名>.py` + 同目录 `README.md`），纯标准库 Python 3、
JSON 输出（`at-view` 是浏览器页面，例外）、退出码有语义。直接用仓库里的
同一份，**不要复制到自己的工作目录**；项目私有的临时脚本放工作目录的
`.tmp/`，打磨成熟后再晋升回这里。

| 工具 | 一句话职责 |
|------|-----------|
| `wn-ping` | 探活：`GET /a/login_mode`，判定实例存活与 `agent_ready` |
| `wn-cli` | 主力客户端：`login / cmd / obj / mnt / check-node / init-node` |
| `at-init-workspace` | 工作目录 `.at/` 脚手架（懒惰模式，绝不重置已有积累） |
| `at-init-cases` | 项目 `atest/` 脚手架：ATEST 骨架、`atest.json` 配置与实例登记样例（只管 `atest/`，不管 `.at/`） |
| `at-run` | 运行器：校验用例 → 解析实例/会话 → 逐例执行 → 写 `report/last`；`--save` 存历史快照，`--record` 录 actual 供建基线（自动保存） |
| `at-baseline` | 基线：`--from` 把 actual 清洗成可移植基线（来源哈希 + `meta.dropped` 留痕），`--audit` 查"用例改了、基线没重审" |
| `at-report` | 报告视图：JSON → Markdown（总览 / 用例表格 / 红灯 diff 与证据 / 趋势）；last → `last/report.md`，保存报告 → `<ts>/report.md` |
| `at-view` | 报告浏览器：本机 HTTP 只读查看 last 当前报告 + 保存历史、用例、diff 与截图；桌面分栏、手机列表→详情 |
| `at-gc` | 报告归档：只归档已保存报告，保留最近 N 次（`report_keep`，默认 3），更早的压成 `report/archive/<ts>.zip`，校验通过才删原件；`last` 永不归档；`at-run` 跑完自动调用 |
| `at-doctor` | 环境自检：Python / atest.json / 用例 / 实例登记 / 可达 / 会话 / 工具 / 报告目录共 8 项，一项命令判断"这台机器能不能跑" |

## 代码约定（Python）

工具是给人**和智能体**读的代码，所以按"注解即文档"来写：

1. **公共函数必须有参数与返回注解**，例如 `def find_runner() -> Optional[Path]:`、
   `bases: list[Path] = []`。空列表/空字典要显式标注元素类型，否则 Pyright 会推成
   `Unknown`，调用方就失去类型信息。
2. **不把 `Unknown` 泄出去**：返回 `Unknown | None` 这类"部分未知"会在 strict 模式下报
   `reportUnknown*`。遇到就先补注解，**不要用 `# type: ignore` 或关规则糊过去**。
3. `Any` 只出现在边界（解析 JSON、读外部输出）；进了内部逻辑就收敛成具体类型。
4. 只用标准库；不引入第三方依赖（智能体的环境里不一定有 pip）。
5. **目标是在 Pyright `strict` 下无告警**，但是**渐进**的：`walnut/pyrightconfig.json`
   现在是 `basic`，某个目录的注解补齐后，把它加进该文件的 `strict` 数组。
   新增/修改的函数按 strict 的标准写，存量代码按触碰补。
6. 检查方式：VSCode 的 Pylance（工作区根在 `walnut` 时读 `pyrightconfig.json`），
   或 `npx pyright`（需要 Node 与网络；没有就靠编辑器）。

行为契约（参数/退出码/输出格式）见
`{WN_DOC_HOME}/public/atest/reference/30-at-tools.md`（`{WN_DOC_HOME}` = 工作区同级 `../wn-doc/`）；
操作套路（先查命令表、纯用命令、找不到就问）见
`{WN_DOC_HOME}/public/skill/use-wn-cli.skill.md`。
