# 过滤器简介

`@reply-to` 为上下文邮件设置回复地址（Reply-To 邮件头），也可以写成 `@reply_to`。

# 用法

```bash
@reply-to [Address1 ...]
```

地址参数与 `@to/@cc/@bcc` 对齐，可以一次给多个地址；单个地址支持：

```bash
reply@example.com                 # 纯地址
reply@example.com=客服             # 地址=显示名
客服 <reply@example.com>           # 标准 RFC 写法：显示名 <地址>
<客服=reply@example.com>           # Walnut 内部写法：<显示名=地址>
```

多个地址可以用多个参数给出，也可以用 `;` 或 `,` 分隔。

如果邮件通道配置了 `smtp.replyTo`，命令里的 `@reply-to` 优先；未提供 `@reply-to` 时才使用配置默认值。

# 示例

```bash
# 指定单个回复地址
mailx channel-2 @to a@b.com @sub hi @content x @reply-to reply@example.com

# 多个回复地址（带显示名）
mailx channel-2 @to a@b.com @sub hi @content x @reply-to 'reply@example.com=客服' support@example.com
```
