# 命令简介

`tmpl` 用来渲染一个字符串模板，支持占位符、循环、分支判断。

## 循环

```bash
# 上下文中有变量 alist 为集合或者数组
# 将循环渲染，每次循环，设置上下文 it 表示当前循环元素
# 同时支持 index 为当前元素下标（可选）
${#loop it,index : alist}
# 在这里可以用 ${index} 以及 ${it.xxx} 获取下标和循环元素
${#end}
```

## 分支判断

```bash
${#if "键":AutoMatch}
# 这里是分支渲染模板
${#else-if "xyz": AutoMatch}
# 这里是分支渲染模板
${#else}
# 这里是分支渲染模板
${#end}
```

# 用法

```bash
tmpl [-showkeys] @load [来源] @vars [变量JSON] @render
  -showkeys    # 开启后，占位符没有值时保留占位输出
```

支持的过滤器：

```bash
@load      # 读取模板内容（参数、-f 文件或管道）
@vars      # 设置上下文变量
@render    # 渲染并输出
```

## 数字占位符

`<int>` / `<long>` / `<float>` / `<double>` 占位符遇到非法数字时抛出 `e.tmpl.value.invalid`，错误信息包含模板表达式、key、原始值和目标数字类型，不会静默转成 0：

```bash
e.tmpl.value.invalid : Template[${Weight<double:0.###>?}] key[Weight] value[13..5] cannot be converted to double
```

## 字符串占位符处理器

String 占位符支持在 `<:...>` 中用 `;` 分隔多个处理器，按声明顺序依次执行：

```bash
@trim                    # 去掉首尾空白
@html                    # HTML 转义（& < > " '），并把换行转为 <br>
@replace'正则','替换'     # 正则替换
@sub=from/to             # 截取子串
@fs=长度.精度            # 限制浮点数长度和精度
:A=Apple,B=Banana        # 字符串映射
upper/lower/camel/kebab/snake  # 大小写转换
```

`@html` 会先把 `&`、`<`、`>`、`"`、`'` 分别转为 `&amp;`、`&lt;`、`&gt;`、`&quot;`、`&#39;`，再把 `\r\n` / `\r` 统一为 `\n` 并转为 `<br>`。占位符缺失走默认值时，默认值同样会经过处理器：

```bash
# 上下文 s = "  <b>hi</b>  "，输出 "&lt;b&gt;hi&lt;/b&gt;"
${s<:@trim;@html>}
# x 缺失，使用默认值并转义，输出 "A &amp; B"
${x<string:@html>?A & B}
```

# 示例

```bash
# 模板来自参数
tmpl @load '你好 ${name}' @vars '{name:"wendal"}' @render

# 模板来自文件
tmpl @load -f ~/tpl.txt @vars '{name:"wendal"}' @render

# 模板和变量都来自管道
echo '{name:"wendal"}' | tmpl @load -f ~/tpl.txt @vars @render

# 占位符无值时保留
tmpl -showkeys @load '你好 ${name}' @render
```
