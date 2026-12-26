# 过滤器简介

`@ping` 模拟 `/wnode/v1/ping`：返回服务器当前时间和 Walnut 版本信息。

# 用法

```bash
wnode @ping [--json]
```

# 示例

```json5
> wnode @ping
{
  "serverTime": "2026-12-19T08:00:00",  // 服务器当前时间（UTC，不带 Z）
  "walnut": {                           // 本机 Walnut 版本信息
    "version": "16.46",                 // 版本号
    "alias": "DEV"                      // 版本代号
  }
}
```
