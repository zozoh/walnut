# 过滤器简介

`@remove` 删除上下文对象 meta 里的键。用点路径定位，一次可以删多条。

默认从对象自身 meta 的顶层开始操作；`-in` 把操作根切到某个键对应的子文档，
等价于给后面的所有路径前面拼上那个键。

# 用法

```bash
o @remove
  [PATH ...]      # 一个或多个点路径，如 pet.age color
  [-in PATH]      # 切换操作根，默认是对象的顶层 meta
  [-dry]          # 只演练不写库，命中情况打到 stderr
```

路径规则：

- `.` 分隔层级：`pet` 是一层，`pet.age` 是两层，层级数不设上限
- 一条命令可以给多个路径，各自独立生效，允许跨层级混用（`pet.age color`）
- `-in pet age color` 与 `pet.age pet.color` 等价；`-in` 只作用于本次 `@remove`
- 不支持通配（`pet.*`）和数组下标；键名本身含 `.` 的对象，暂不能用本命令删除

行为约定：

- 内置键 `id ph pid nm race ct lm sha1 data d0-d9` 受保护：命中即报 `e.o.remove.protected` 并终止，对象不做任何修改
- 键不存在、路径中途断掉、中间层不是子文档（是标量 / 数组），都算"没删到"，静默跳过；批量处理时不会因为某个对象不符而中断
- 只改 meta，不动 `nm` / `pid` 这类结构性字段，也绝不删除对象本身
- 删除会同步到上下文对象上，后面接 `@json` / `@value` 看到的就是删除之后的样子
- 不写库时（`-dry` 或路径全都没命中），不会产生一次无意义的 IO 写入

# 示例

```bash
#--------------------------------------------------------
# 假设有一个对象：color="white"，pet={name:"xiaobai", age:15}
#--------------------------------------------------------
# 删顶层键
o abc @remove color @json '^(id|pet|color)$' -cqn
{"id":"0cnhdbir8sin3q88himugvf40h","pet":{"name":"xiaobai","age":15}}

# 删子文档里的字段
o abc @remove pet.age @json '^(id|pet)$' -cqn
{"id":"0cnhdbir8sin3q88himugvf40h","pet":{"name":"xiaobai"}}

# 一次删多条，跨层级也行
o abc @remove pet.name color

# 用 -in 切换根，等价于 pet.age
o abc @remove -in pet age

# 先演练，看清哪些路径命中
o abc @remove pet.age -dry
```

# 变更说明

旧写法把第一个参数当"容器"、后面的参数当"容器内的键"：

```bash
o abc @remove pet age     # 旧：删 pet.age
```

现在统一成路径，上述写法已废弃，等价写法是 `@remove pet.age` 或 `@remove -in pet age`。
新语义下 `@remove pet age` 表示"删 pet，再删 age"，别混用。
