# 命令简介

`wnode` 是 Walnut 节点侧 1.2 agent-walnut 契约的控制台命令，供管理员在 `wn-term` 里直接探活、查看域信息、重算 schema、执行 `app init`。

它和本机 HTTP 接口 `/wnode/v1/*` 共用 `WNodeService`，但不走 HTTP 的令牌、来源地址和 `wnode-*` 配置检查。

# 权限

- `root` 组或 `wnode` 组的成员及以上（MEMBER、ADMIN）：可以操作任意域。
- 否则必须是自己所在域（主组）的 `ADMIN`，且只能操作自己的域。

# 用法

```bash
wnode @ping   [-cqn]
wnode @info   <domain> [-reload-schema] [-force-check] [-cqn]
wnode @schema [-cqn]
wnode @init   <domain>[,<domain>...] ... [-cqn]
```

子命令也可以写成不带 `@` 的形式，譬如 `wnode ping`。

`-cqn` 等 JSON 输出参数与其它命令一致。输出的是契约里的 `data` 对象，不是带 `ok` 的 AjaxReturn 外壳。

# 过滤器列表

```bash
@ping     # 模拟探活
@info     # 查看域信息
@schema   # 重算域 schema
@init     # 执行 app init
```
