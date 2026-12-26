# 过滤器简介

`@init` 模拟 `/wnode/v1/init`：用域主用户的身份执行指定域的 `app init`。

# 用法

```bash
wnode @init <domain>[,<domain>...] ... [-cqn]
  # <domain>  # 必填；一个参数可以是单个域名，也可以是半角逗号分隔的多个域名
  # -cqn      # JSON 输出格式开关
```

多个域按展开后的顺序逐个初始化；单域输出一个对象，多域输出按请求顺序排列的数组。某个域失败时整条命令报错，前面已经成功的结果不回滚。

域名缺失或不合法时报 `e.wnode.init.bad_req`。

# 输出

每项是初始化后的 `domain.version.json` 内容，再加上域名：

| 字段 | 说明 |
|---|---|
| `name` | 域名 |
| `version` | 初始化后的版本 |
| `layout-fingerprint` | 初始化后的布局指纹 |
| `init-at` | 初始化时间，即 `domain.version.json` 对象的 `lm` |

# 权限

`root` / `wnode` 组的成员及以上可初始化任意域；域管理员只能初始化自己的域。

# 示例

```bash
wnode @init demo
wnode @init demo,report -cqn
wnode @init demo report
```
