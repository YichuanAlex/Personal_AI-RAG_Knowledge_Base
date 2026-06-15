# Claude Code 入口

**完整约定见 [`AGENTS.md`](./AGENTS.md)**（与本文件共享，改约定只改 AGENTS.md）。

## 代码关键点

1. **RestSwaggerCatalogSync.java:64-72** — 在 `syncAll()` 的 partitions 循环中跳过：
   - `gateway-` 前缀分区 — 手动网关分区，不参与同步
   - `unknown` 分区 — Consul 服务缺少 `regFrom` 标签的伪分区
2. **RestSwaggerCatalogSync.java:124-127** — 在 `syncPartition()` 的 groups 循环中过滤 `excludeGroups`（默认 `ccp.server`, `winex.appfw`），框架内置分组不生成 catalog/swagger 文件

## 常用 Skills

| 命令/场景 | Skill |
|-----------|-------|
| 启停、查端口、看日志 | `agentrt-devctl` |
| 改代码后验收 | `agentrt-verify` |
| 排查修复 bug | `agentrt-bugfix` |

Skills 目录：`.agents/skills/`

## 开发约定

- **测试完毕必须清理端口**：通过启动服务（如 `java -jar`、`mvn spring-boot:run`）测试程序后，在测试结束时主动 kill 占用的端口（`kill $(lsof -ti:<port>)`），不要留给用户手动清理。

## 文档速查

- 测试：`agt2java/docs/testcase/`
- 架构：`agt2java/docs/architecture/`
- 代码规范：`agt2java/docs/conventions.md`


