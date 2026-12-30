# 过滤器简介

`@info` 模拟 `/wnode/v1/info`：查看一个或多个域的版本、域主用户、数据源摘要和 `check-domain` 结果。

# 用法

```bash
wnode <domain>... @info [--reload-schema] [--force-check] [--cqn]
  # <domain>         # 必填，要查看的域名；可以给 1-n 个
  # --reload-schema  # 强制重算这些域的 schema；默认复用未过期缓存，缺失/过期才自动生成
  # --force-check    # 忽略 check-domain 缓存，强制重跑检测脚本
  # --cqn           # JSON 输出格式开关
```

一个域输出一个对象，多个域输出按参数顺序排列的数组。域名缺失或不合法时报 `e.wnode.info.bad_req`；域不存在时报 `e.wnode.info.domain_not_found`。

`daos[]` 按 `~/.dao/*.dao.json` 列出该域的全部 DAO。每个 DAO 有未过期的 schema 缓存就用缓存；缓存缺失或过期时，先连库生成并写回缓存。schema 缓存对象的 `expi` 是生成时间后 2 小时。生成失败时 DAO 仍列出，但只有 `name`、`type`、`database`、`history`，其它字段省略。带 `--reload-schema` 会强制重算并写缓存。

# 权限

`root` / `wnode` 组的成员及以上可查任意域；其他用户必须是所查每个域对应组的 `ADMIN`。

# 示例

```json5
> wnode demo @info
{
  "protocol": "WN-NODE-INFO/1",         // 响应协议
  "serverTime": "2026-12-19T08:00:00",  // 服务器当前时间（UTC，不带 Z）
  "walnut": {                           // 本机 Walnut 版本信息
    "version": "16.53",                 // 版本号
    "alias": "DEV"                      // 版本代号
  },
  "name": "demo",                       // 域名
  "version": "1.1.17",                  // ~/.domain/domain.version.json 的 version
  "layout-fingerprint": "30d58920...",  // 同文件的 layout-fingerprint
  "init-at": "2026-12-19T08:00:00",     // domain.version.json 对象的 lm（UTC，无时区后缀）
  "owner": {                            // 域主用户，WnUser.toBean(WnRoleLoader) 的结果
    "nm": "demo",                       // 用户名
    "email": "zozoh@qq.com",            // 邮箱
    "roles": { "demo": "ADMIN" },       // 该用户在各个组的角色
    "mainRole": "ADMIN"                 // 主组角色
  },
  "daos": [                             // 域定义的全部 DAO；schema 生成失败时只带前四个基础字段
    {
      "name": "default",                // DAO 名
      "type": "mysql",                  // JDBC URL 的协议类型
      "database": "demo",               // JDBC URL 的数据库名
      "history": "~/.domain/hislog.json", // dao.json 里的 history 配置
      "schema": "fa48501d4e9...",       // schema 缓存文件内容字节的 SHA1
      "tables": 98,                     // definition.tables 的数量
      "views": 5,                       // definition.views 的数量
      "glanceAt": "2026-12-19T08:00:00" // 最近一次生成时间（缓存对象的 lm）
    }
  ],
  "check-domain": {                     // check-domain.js 的标准输出（AjaxReturn）；没有脚本或失败时为 null
    "ok": true,                         // 脚本执行是否成功
    "data": {                           // 脚本返回的状态对象
      "ls-attachments": true,
      "fail-mails": 0
    }
  }
}
```

多个域时输出数组，每个元素与上面的对象同形，例如：

```bash
wnode demo1 demo2 @info --cqn
```
