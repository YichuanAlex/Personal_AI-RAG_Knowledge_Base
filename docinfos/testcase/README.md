# 测试用例目录（testcase）

E2E / 联调测试：**用例定义**、**脚本**、**执行记录**、**汇总报告**。

改代码后的验收流程见 Skill **`agentrt-verify`**（`.agents/skills/agentrt-verify/`）。

## 目录结构

```
testcase/
├── README.md                              ← 本文件
├── basic-tools-natural-language-test.md   ← 用例定义（稳定，51 条 prompt）
├── scripts/                               ← 可执行脚本
│   └── run-basic-tools-batch.sh
├── records/                               ← 某次运行的记录（带日期）
├── reports/                               ← 跨轮次汇总报告
└── screenshots/                           ← 浏览器截图留证（按需放入）
```

## 用例索引

| 用例 | 文件 | 说明 |
|------|------|------|
| 智能体任务调度（71 条 UT/IT/E2E） | [agent-job-scheduler-test.md](./agent-job-scheduler-test.md) | Job 调度；门禁脚本见下 |
| Job 测试门禁脚本 | [scripts/run-agent-job-tests.sh](./scripts/run-agent-job-tests.sh) | `--unit` / `--it` / `--live` / `--all` |
| 全工具自然语言（51 条） | [basic-tools-natural-language-test.md](./basic-tools-natural-language-test.md) | 内置 + MCP 工具 |
| 批量 curl 发送 | [scripts/run-basic-tools-batch.sh](./scripts/run-basic-tools-batch.sh) | 需 session id |

## 记录与报告

| 类型 | 文件 | 说明 |
|------|------|------|
| 记录 | [records/20260519-basic-tools-batch-record.md](./records/20260519-basic-tools-batch-record.md) | 全工具批量 + 落库验证 |
| 记录 | [records/20260519-batch-8tools-browser.md](./records/20260519-batch-8tools-browser.md) | Batch 8 工具浏览器验收 |
| 报告 | [reports/tools-test-report.md](./reports/tools-test-report.md) | 各工具状态汇总 |

## 怎么跑

### 前置

```bash
cd /Users/admin/Documents/agentrt
./devctl.sh restart all && ./devctl.sh status
```

- chatmsg 手工测：`http://127.0.0.1:3700`（新建会话）
- MDT 工作台：`http://127.0.0.1:5010`（部分历史记录用此入口）
- MCP 临床工具：ihsmdt `:8091` 须运行

### 手工

在 UI 新建会话，按 [basic-tools-natural-language-test.md](./basic-tools-natural-language-test.md) 逐条发送。

### 脚本批量（API）

```bash
# 先在 chatmsg/5010 新建会话，复制 session id
./scripts/run-basic-tools-batch.sh <session_id> [delay_seconds]
# 默认 delay=18s；日志 /tmp/agentrt-basic-tools-batch-*.log
```

### 跑完留证

新的一次性结果 → `records/YYYYMMDD-简述.md`；汇总更新 → `reports/`。

## 与 Maven 测试的区别

| | `docs/testcase/` | `src/test/java/` |
|---|------------------|------------------|
| 类型 | E2E / 联调 / 浏览器 | 单元 / 集成 |
| 运行 | 手工、curl、浏览器 | `mvn test` |
