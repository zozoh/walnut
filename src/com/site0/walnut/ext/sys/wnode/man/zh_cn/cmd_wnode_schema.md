# 过滤器简介

`@schema` 模拟 `GET /wnode/v1/schema`：查看一个或多个域的 schema 描述对象。

# 用法

```bash
wnode <domain>... @schema [--reload-schema] [--cqn]
  # <domain>         # 必填，要查看的域名；可以给 1-n 个
  # --reload-schema  # 默认只读未过期缓存；带上才强制连库重算并写回
  # --cqn           # JSON 输出格式开关
```

默认（不带 `--reload-schema`）只读 `~/.dao/schema-cache/<dao>.schema.json` 的已有且未过期对象，不连库；没有可用缓存对象的 DAO 不列出。带 `--reload-schema` 时按 DAO 连库重算：成功项写新对象，失败项保留旧对象（没有旧对象就不写）。写缓存时把对象的 `expi` 设为生成时间后 2 小时，过期对象视为不存在。

省略域名时报 `e.wnode.schema.bad_req`。

# 权限

`root` / `wnode` 组的成员及以上可查任意域；其他用户必须是所查每个域对应组的 `ADMIN`。

# 示例

```json5
> wnode demo @schema
{
  "protocol": "WN-NODE-SCHEMA/1",       // 响应协议
  "serverTime": "2026-12-19T08:00:00",  // 服务器当前时间（UTC，不带 Z）
  "domains": [                          // 域名可以给多个；按参数顺序
    {
      "name": "demo",                   // 域名
      "daos": [                         // 每个 DAO 的结果
        {
          "name": "default",            // DAO 名
          "ok": true,                   // 该 DAO 是否成功
          "type": "mysql",              // JDBC URL 的协议类型
          "database": "demo",           // JDBC URL 的数据库名
          "history": "~/.domain/hislog.json", // dao.json 的 history 配置
          "schema": "fa48501d4e9...",   // schema 缓存文件内容字节的 SHA1
          "tables": 98,                 // definition.tables 的数量
          "views": 5,                   // definition.views 的数量
          "glanceAt": "2026-12-19T08:00:00", // 最近一次生成时间（缓存对象的 lm）
          "definition": {               // 标准 schema 描述对象，也是缓存文件的内容
            "defaultCharset": "utf8mb4",                // 数据库默认字符集
            "defaultCollation": "utf8mb4_0900_ai_ci",   // 数据库默认排序规则
            "defaultEngine": "InnoDB",                  // 数据库默认存储引擎
            "tables": [                                 // 基础表，按表名排序
              {
                "name": "user",                         // 表名
                "engine": "InnoDB",                     // 与数据库默认不同时才输出
                "charset": "utf8mb4",                   // 与数据库默认不同时才输出
                "collation": "utf8mb4_0900_ai_ci",      // 与数据库默认不同时才输出
                "columns": [                            // 字段，保持表中的顺序
                  {
                    "name": "id",                       // 字段名
                    "type": "VARCHAR(32)",              // 完整列类型
                    "notNull": true,                    // 仅在 NOT NULL 时输出（默认 false 省略）
                    "default": "'x'",                   // 默认值的 SQL 文本；没有或为 null 时省略
                    "charset": "utf8mb4",               // 与表默认不同时才输出
                    "collation": "utf8mb4_0900_ai_ci",  // 与表默认不同时才输出
                    "extra": "auto_increment"           // MySQL EXTRA 原文；没有时省略
                  }
                ],
                "indexes": [                            // 索引，按索引名排序
                  { "name": "PRIMARY", "unique": true, "columns": ["id"] } // columns 按索引内列顺序
                ],
                "foreignKeys": [                        // 外键，按约束名排序；没有时为空数组
                  {
                    "name": "fk_user_group",            // 约束名
                    "columns": ["group_id"],            // 本表的列
                    "references": {                     // 引用的表与列
                      "table": "user_group",
                      "columns": ["id"]
                    },
                    "onDelete": "CASCADE",              // 删除规则
                    "onUpdate": "RESTRICT"              // 更新规则
                  }
                ]
              }
            ],
            "views": [                                  // 视图，按视图名排序；没有时为空数组
              {
                "name": "v_user",                       // 视图名
                "createSql": "CREATE ALGORITHM=UNDEFINED ... VIEW v_user AS select ..." // SHOW CREATE VIEW 的原文
              }
            ]
          }
        },
        {
          "name": "report",             // 失败的 DAO 只带 name/ok/errCode/msg
          "ok": false,                  // 刷新失败
          "errCode": "e.wnode.schema.dao_failed", // 失败错误码
          "msg": "..."                  // 失败原因
        }
      ]
    }
  ]
}
```
