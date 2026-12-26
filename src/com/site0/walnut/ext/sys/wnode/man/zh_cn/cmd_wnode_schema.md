# 过滤器简介

`@schema` 模拟 `/wnode/v1/schema`：重算域名下各 DAO 的 schema 描述对象，并返回结果。

# 用法

```bash
wnode @schema [-cqn]
```

`root` / `wnode` 组的成员及以上会重算全部域；域管理员只重算自己所在的域。

响应协议是 `WN-NODE-SCHEMA/1`。整体成功只表示请求已处理，每个 DAO 是否刷新成功看 `domains[].daos[].ok`；失败项带 `errCode` 和 `msg`，例如 `e.wnode.schema.dao_failed`。

# 输出

| 字段 | 说明 |
|---|---|
| `protocol` | 固定为 `WN-NODE-SCHEMA/1` |
| `serverTime` | 服务器当前时间（UTC） |
| `domains[].name` | 域名 |
| `domains[].daos[]` | 每个 DAO 的刷新结果 |

成功项带 `name`、`ok: true`、`type`、`database`、`history`、`schema`（文件字节的 SHA1）、`tables`、`views`、`glanceAt`，以及 `definition`（schema 描述对象）。失败项只带 `name`、`ok: false`、`errCode`、`msg`。

# 示例

```bash
wnode @schema -cqn
```
