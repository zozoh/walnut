# 过滤器简介

`@init` 模拟 `/wnode/v1/init`：用域主用户的身份执行指定域的 `app init`。

# 用法

```bash
wnode <domain>... @init [--json]
  # <domain>  # 必填，要初始化的域名；可以给 1-n 个
  # --json    # JSON 输出开关
```

多个域按参数顺序逐个初始化；单域输出一个对象，多域输出按请求顺序排列的数组。某个域失败时整条命令报错，前面已经成功的结果不回滚。同一域同一时间只允许一个初始化（域级锁）。

省略域名时报 `e.wnode.init.bad_req`。

# 权限

`root` / `wnode` 组的成员及以上可初始化任意域；其他用户必须是所初始化每个域对应组的 `ADMIN`。

# 示例

```json5
> wnode demo @init
{
  "name": "demo",                       // 域名
  "version": "1.1.17",                  // 初始化后的 domain.version.json 的 version
  "layout-fingerprint": "30d58920...",  // 初始化后的 layout-fingerprint
  "init-at": "2026-12-19T08:00:00"      // 初始化时间，即 domain.version.json 对象的 lm（UTC，无时区后缀）
}
```

多个域：

```bash
wnode demo1 demo2 @init --json
```

输出是按参数顺序排列的数组，每个元素与上面的对象同形。
