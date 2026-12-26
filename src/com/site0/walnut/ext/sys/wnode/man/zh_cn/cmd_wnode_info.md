# 过滤器简介

`@info` 模拟 `/wnode/v1/info`：查看一个域的版本、域主用户、数据源摘要和 `check-domain` 结果。

# 用法

```bash
wnode @info <domain> [-reload-schema] [-force-check] [-cqn]
  # <domain>         # 必填，要查看的域名
  # -reload-schema   # 重算该域的 schema；默认读已有缓存，不连库
  # -force-check     # 忽略 check-domain 缓存，强制重跑检测脚本
  # -cqn             # JSON 输出格式开关
```

域名缺失或不合法时报 `e.wnode.info.bad_req`；域不存在时报 `e.wnode.info.domain_not_found`。

# 输出

输出字段与 1.2 契约的 `/wnode/v1/info` `data` 一致：

| 字段 | 说明 |
|---|---|
| `protocol` | 固定为 `WN-NODE-INFO/1` |
| `serverTime` | 服务器当前时间（UTC） |
| `walnut` | `{version, alias}` |
| `name` | 域名 |
| `version` | `domain.version.json` 的版本 |
| `layout-fingerprint` | `domain.version.json` 的布局指纹 |
| `init-at` | `domain.version.json` 对象的 `lm`（初始化时间） |
| `owner` | 域主用户元数据（参考 `me -json`） |
| `daos[]` | 有 schema 缓存的 DAO 摘要：`name`、`type`、`database`、`history`、`schema`、`tables`、`views`、`glanceAt` |
| `check-domain` | 检测脚本的结果对象；没有或执行失败时为 `null` |

# 权限

`root` / `wnode` 组的成员及以上可查任意域；域管理员只能查自己的域。

# 示例

```bash
wnode @info demo -cqn
wnode @info demo -reload-schema -force-check
```
