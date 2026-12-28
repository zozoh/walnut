# 命令简介

`wnode` 是 Walnut 节点侧 1.2 agent-walnut 契约的控制台命令，供管理员在 `wn-term` 里直接探活、查看域信息、查看或重算 schema、执行 `app init`。

它和本机 HTTP 接口 `/wnode/v1/*` 共用 `WNodeService`，但不走 HTTP 的令牌、来源地址和 `wnode-*` 配置检查。

域写在主命令参数里，可以给 1-n 个，放在 `@子命令` 前面：

```bash
wnode demo @schema
wnode demo1 demo2 @schema
```

# 权限

- `root` 组或 `wnode` 组的成员及以上（MEMBER、ADMIN）：可以操作任意域。
- 其他用户：`@info`、`@schema`、`@init` 指定的**每个域**，都必须是该域对应组的 `ADMIN`。
- `@ping` 只要求有登录身份。

# 用法

```bash
wnode @ping               [--cqn]
wnode <domain>... @info   [--reload-schema] [--force-check] [--cqn]
wnode <domain>... @schema [--reload-schema] [--cqn]
wnode <domain>... @init   [--cqn]
```

参数默认写作长名（`--xxx`），选项跟在 `@子命令` 后面。

- `<domain>...`：必填，1-n 个域名。
- `--reload-schema`：强制连库重算并写回 schema；`@info` 默认复用未过期缓存，缺失或过期才自动生成，`@schema` 默认只读已有未过期缓存、不连库。
- `--force-check`：忽略 `check-domain` 的一小时缓存，强制重跑检测脚本。
- `--cqn`：JSON 输出格式开关（与 `-cqn` 等价）。
- 输出的是契约里的 `data` 对象，不是带 `ok` 的 AjaxReturn 外壳。
- `@info` / `@init` 指定多个域时输出数组（按参数顺序）；`@schema` 的输出始终带 `domains[]`。

# 过滤器列表

```bash
@ping     # 模拟探活
@info     # 查看域信息
@schema   # 查看或重算域 schema
@init     # 执行 app init
```
