# 过滤器简介

`@expect` 断言**最近一次** `@exec` / `@query` 的结果；不匹配就抛错。

放在 `@trans` 内时，抛错会由 `cmd_sqlx` 统一回滚整个事务；适合“批量更新必须命中 N 行，否则整批回滚”的场景。

# 用法

```bash
sqlx @expect
  [field]      # 可选；默认 updateCount
  <value>      # 期望的整数
```

- `field` 可选值：
  - `updateCount`（默认）：最近一次 `@exec` 的影响行数；批量执行时为各语句影响行数之和
  - `batchTotal`：批量执行时各语句影响行数之和（兼容字段，与 `updateCount` 相同）
  - `rowCount`：`@query` 返回的行数
- 只做**精确匹配**；`value` 必须是整数。
- 只读**最近一次** `@exec` / `@query` 的结果；`@exec -noresult` 仍会记录最近一次结果供 `@expect` 使用，只是不输出、不累加到 `result`。
- 支持简写：`@expect 3` 等价于 `@expect updateCount 3`。

# 错误

| 错误键 | 含义 |
|---|---|
| `e.cmd.sqlx_expect.noValue` | 没给期望值 |
| `e.cmd.sqlx_expect.tooManyArgs` | 超过 2 个参数 |
| `e.cmd.sqlx_expect.badValue` | 期望值不是整数 |
| `e.cmd.sqlx_expect.noResult` | 前面没有可断言的 result |
| `e.cmd.sqlx_expect.badResult` | result 类型与 field 不匹配 |
| `e.cmd.sqlx_expect.badField` | field 不认识 |
| `e.cmd.sqlx_expect.fail` | 数量不匹配；reason 带 `field` / `expected` / `actual` |

# 示例

```bash
# 批量更新必须命中 3 行，否则事务回滚
sqlx @trans
  @vars =BILL -as list -reset
  @exec billing_line.update_post_ar -batch
  @expect updateCount 3
  @json -cqn
```

```bash
# 查询必须正好 1 行
sqlx @vars '{"filter":{"id":"x"}}' @query pet.fetch @json -cqn
sqlx @expect rowCount 1
```
