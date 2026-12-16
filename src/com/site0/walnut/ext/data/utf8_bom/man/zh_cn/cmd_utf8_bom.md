# 命令简介

`utf8_bom` 用来检查并补齐文件的 UTF-8 BOM 头。

# 用法

```bash
utf8_bom -add <文件路径> [-quiet]
  -add        # 检查文件；开头没有 UTF-8 BOM（EF BB BF）则补上并回写，已有则跳过
  -quiet      # 静默执行，不输出提示信息
```

- `<文件路径>` 必须是普通文件；目标是目录会报错。
- 非静默模式在补上后输出 `已经添加完成 BOM`，已存在时输出 `已存在 BOM，跳过`。

# 示例

```bash
# 给导出的 CSV 补上 UTF-8 BOM，方便 Excel 正确识别编码
utf8_bom -add ~/tmp/daily_report/wip_accrual_report_x.csv

# 静默执行
utf8_bom -add ~/tmp/daily_report/wip_accrual_report_x.csv -quiet
```
