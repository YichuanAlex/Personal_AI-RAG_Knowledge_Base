# 演示计算器 CLI（system_calc）

对两个数字做加减乘除，用于验证 **cli-package** 形态、带枚举参数的 tool 调用，以及 AgentRT CliTool 执行链路。

| 目录 | 用途 | 服务器要不要 |
|------|------|-------------|
| `dist/` | 运行产物 `cli.bundle.cjs` | ✅ 要 |
| `bin/`、`tool.yaml` | 入口与工具注册 | ✅ 要 |
| `dev/` | 源码、npm、构建脚本 | ❌ 不要 |

---

## 目录结构

**运行时（服务器 / 冒烟）：**

```text
system_calc/
├── tool.yaml
├── bin/system-calc-cli
└── dist/cli.bundle.cjs
```

**开发态：**

```text
system_calc/dev/
├── package.json
├── build-bundle.sh
└── scripts/
    ├── cli.js       # list / run 路由
    ├── tools.js     # 工具注册
    ├── calc.js      # 计算逻辑
    └── envelope.js  # JSON 信封
```

---

## 环境要求

- **Node.js 18+**（运行时只需 `node`，不需要 `node_modules`）

---

## 命令行用法

在 `system_calc/` 目录下执行（或写绝对路径）。

### 列出工具

```bash
bin/system-calc-cli list --json
```

示例输出：

```json
{
  "success": true,
  "data": {
    "tools": ["calc"],
    "count": 1
  }
}
```

### 执行计算

```bash
bin/system-calc-cli run calc --json '{"a":9,"b":3,"op":"*"}' --json-output
```

成功响应：

```json
{
  "success": true,
  "data": {
    "tool": "system_calc",
    "expression": "9 * 3",
    "result": 27
  }
}
```

失败响应（例如除零）：

```json
{
  "success": false,
  "error": "division by zero"
}
```

### 更多示例

```bash
# 加法
bin/system-calc-cli run calc --json '{"a":10,"b":2,"op":"+"}' --json-output

# 减法
bin/system-calc-cli run calc --json '{"a":10,"b":3,"op":"-"}' --json-output

# 除法
bin/system-calc-cli run calc --json '{"a":8,"b":2,"op":"/"}' --json-output
```

---

## 参数说明（`calc` 子命令）

| 参数 | 类型 | 必填 | 说明 |
|------|------|------|------|
| `a` | number | ✅ | 左操作数 |
| `b` | number | ✅ | 右操作数 |
| `op` | string | ✅ | 运算符，枚举：`+` `-` `*` `/` |

---

## 在 AgentRT 中使用

`tool.yaml` 将本子命令暴露为 LLM 工具名 **`system_calc`**（`expose_as`）。

平台扫描后，模型可直接调用，无需手写 CLI 命令。等价参数示例：

```json
{ "a": 9, "b": 3, "op": "*" }
```

聊天里可这样验证：

```text
请调用 system_calc，参数 a=9 b=3 op=*，并汇报 success 与 result。
```

Java 侧实际执行的命令类似：

```bash
bin/system-calc-cli run calc --json '{"a":9,"b":3,"op":"*"}' --json-output
```

---

## 开发：改源码并重新打包

```bash
cd agentrt/dgspace/system/tools/system_calc/dev
npm install
npm run build:bundle    # 生成 ../dist/cli.bundle.cjs
```

构建完成后自测：

```bash
cd ..
bin/system-calc-cli list --json
bin/system-calc-cli run calc --json '{"a":6,"b":3,"op":"*"}' --json-output
```

也可跑上级目录的冒烟脚本（包含本工具）：

```bash
cd agentrt/dgspace/system/tools
./smoke_test.sh
```

---

## 常见问题

**`未找到 dist/cli.bundle.cjs`**

在 `dev/` 执行 `npm install && npm run build:bundle`。

**`a and b must be numbers`**

`a`、`b` 必须是数字；JSON 里不要传字符串（如 `"9"` 在部分路径下可能异常）。

**`op must be one of + - * /`**

`op` 只能是四个运算符之一，且为单字符字符串。

**`division by zero`**

`op` 为 `/` 时 `b` 不能为 0。
