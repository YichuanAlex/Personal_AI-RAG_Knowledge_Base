# S1/S3 单模块集成 — 验收记录

> 对应计划：[`docs/superpowers/plans/2026-06-09-s1-s3-single-module-integration.md`](../superpowers/plans/2026-06-09-s1-s3-single-module-integration.md)

## 构建验收（P0）

| 项 | 命令 | 结果 |
|----|------|------|
| 双 JAR | `mvn clean package -DskipTests && ls target/agentrt-*.jar` | thin + exec 均存在 |
| 单元测试 | `mvn -Dtest=DualArtifactBuildTest,AgentRTPropertiesTest,AgentRTPropBridgeTest,AgentRTAutoConfigurationTest,AgentRTWebMvcConfigurerTest test` | 待填写 |

## S3 独立服务（exec JAR）

| 项 | 说明 | 结果 |
|----|------|------|
| 启动 | `java -jar target/agentrt-*-exec.jar --spring.profiles.active=standalone` | 待填写 |
| 健康 | `curl http://127.0.0.1:5700/ping` | 待填写 |
| chatmsg | 浏览器新建会话端到端 | 待填写 |

## S1 嵌入式（Starter）

| 项 | 说明 | 结果 |
|----|------|------|
| Maven 依赖 | 宿主依赖 `agentrt-*.jar`（非 exec） | 待填写 |
| 路由前缀 | `GET /agentrt/ping` → pong | MockMvc 测试通过 |
| Flyway | `agentrt.persistence.flyway-enabled=true` + schema `agentrt` | 待集成环境验证 |

## 备注

- exec JAR 本地冒烟需可写 `agentrt.root-dir`（profile `application-local.properties` 默认路径可能不存在于其他机器）
- Properties 配置验收见 [`agentrt-properties-config.md`](./agentrt-properties-config.md)
- 完整 Flyway 表结构 migration 后续从 `docs/db_tables/migrations/` 补充
