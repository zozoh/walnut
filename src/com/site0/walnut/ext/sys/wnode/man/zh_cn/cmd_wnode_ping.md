# 过滤器简介

`@ping` 模拟 `/wnode/v1/ping`：返回服务器当前时间和 Walnut 版本信息。

# 用法

```bash
wnode @ping [-cqn]
```

# 示例

```bash
> wnode @ping
{
  "serverTime": "2026-12-19T08:00:00Z",
  "walnut": {
    "version": "16.44",
    "alias": "DEV"
  }
}
```
