# AgentRT Properties 配置验收

> 对应 plan：`docs/superpowers/plans/2026-06-09-agentrt-properties-config.md`

## S3 独立部署

| 项 | 步骤 | 期望 |
|----|------|------|
| 引导加载 | `application.properties` 存在 `spring.config.import` → `META-INF/agentrt/agentrt-default.properties` | 启动无 ERROR |
| 外置覆盖 | 复制 `config/agentrt.properties.example` → `config/agentrt.properties`，修改 `agentrt.dgspace.repo-root` | 日志/RestTool 路径变化 |
| 无 bundles | 配置中无 `bundles` 键 | 启动 WARN 不出现 bundles 相关 ERROR |
| 健康检查 | `curl http://127.0.0.1:5700/ping` | `pong` |
| MCP | `agentrt.mcp-server.enabled=true` | `/mcp` 可访问 |

## S1 嵌入式（宿主侧，另开 MDT plan）

| 项 | 期望 |
|----|------|
| 宿主 `spring.config.import` 引入 `config/agentrt.properties` | AgentRT 全量在 `agentrt.*` |
| 宿主 Oracle DS 保持 `@Primary` | AgentRT 使用 `agentrtDataSource` |
| HTTP | `curl http://宿主:端口/agentrt/ping` → pong |

## 单测

```bash
cd agt2java
mvn -Dtest=AgentRTConfigImportTest,PropertiesConfigurationBinderTest,AgentRTDataSourceAutoConfigurationTest,AgentRTStandaloneSmokeTest test
mvn test   # 全量
```

## 发布物

```bash
./release.sh s3 --local   # dist/s3-*/config/*.example
./release.sh s1 --local   # dist/s1-*/config/*.example
```

交付包应含：

- `config/agentrt.properties.example`
- `config/agentrt-standalone.properties.example`
- `config/agentrt-embedded.properties.example`
