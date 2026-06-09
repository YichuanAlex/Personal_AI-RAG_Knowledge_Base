# AgentRT Properties 配置方案

> 版本：v1.0 · 日期：2026-06-09 · 状态：**设计稿（待评审）**  
> 范围：**agt2java 智能体后端**（S3 独立 + S1 嵌入式 Starter）  
> 关联：[`S1-S3单模块集成方案.md`](./S1-S3单模块集成方案.md)、[`集成方案.md`](./集成方案.md)、[`数字空间.md`](./数字空间.md)

---

## 1. 背景与问题

### 1.1 现状

| 维度 | 现状 |
|------|------|
| 格式 | 以 `application.yml` / `application-{profile}.yml` 为主 |
| 加载 | 两套并行：`YamlBinder` 静态读 classpath YAML；Spring `Environment` 只绑定少量 `agentrt.*` |
| 命名空间 | **扁平混用**：`rootDir`、`memory.*`、`provider.*`、`dgspace.*` 与 `agentrt.mode` 等同文件并存 |
| S1 嵌入 | 宿主需改 `spring.datasource`、`spring.jpa`、`spring.ai.openai` 等 **Spring 全局项**，与 MDT/HIS 配置纠缠 |

### 1.2 痛点

1. **宿主污染**：嵌入 MDT 后，AgentRT 的 LLM、PG 数据源、JPA、MCP 等与宿主 Oracle / MCP 配置写在同一 YAML，难以维护与审计。
2. **打包交付不清**：thin JAR 交付后，宿主不知道「哪些键属于 AgentRT、哪些属于宿主」。
3. **YamlBinder 与 Spring 双轨**：`AgentRTProp.INSTANCE` 仍读 classpath YAML，S1 场景下宿主外置配置无法完整生效。
4. **运维习惯**：生产环境更倾向 `.properties` + 外置目录；YAML 嵌套与密钥管理在部分团队不友好。

### 1.3 目标

| 目标 | 说明 |
|------|------|
| **格式统一** | agt2java 内置与交付模板改为 **Properties** |
| **命名空间隔离** | 业务配置 **全部** 落在 `agentrt.*` 前缀下 |
| **宿主零混杂** | 宿主 `application.properties` 仅保留 **一行 import** + 自身业务键；**不写** AgentRT 细节 |
| **双形态一致** | S3 外置 `config/agentrt.properties`；S1 同样文件，与宿主配置物理分离 |
| **可渐进迁移** | 过渡期兼容旧 YAML（只读、deprecated），最终移除 `YamlBinder` |

---

## 2. 设计原则

1. **Single Namespace**：凡 AgentRT 运行时读取的配置，键名必须以 `agentrt.` 开头（Spring relaxed binding 下等价于 YAML 的 `agentrt:` 块）。
2. **Bring Your Own File**：打包 JAR **不含** 生产密钥；只含 `agentrt-default.properties` 默认值。环境差异通过 **外置文件** 或环境变量覆盖。
3. **Don't Touch Host Spring Keys**：不再要求宿主修改 `spring.datasource` / `spring.jpa` / `spring.ai.*` 来适配 AgentRT；由 Starter 内部根据 `agentrt.datasource.*` 等自建 Bean。
4. **Import, Don't Merge**：宿主通过 `spring.config.import` 引入 AgentRT 配置，而不是把 AgentRT 键抄进宿主主配置。
5. **Profile 外置**：`standalone` / `embedded` 由 **AgentRT 自有 profile 文件** 表达，不与宿主 `spring.profiles.active` 强耦合。

---

## 3. 配置文件布局

### 3.1 JAR 内（agt2java 打包产物）

```
src/main/resources/
├── application.properties              # 极简引导（仅 spring.application.name + config.import）
├── META-INF/agentrt/
│   ├── agentrt-default.properties      # 全量默认（无密钥、无环境 IP）
│   ├── agentrt-standalone.properties   # S3 增量默认
│   └── agentrt-embedded.properties     # S1 增量默认
└── META-INF/spring/
    └── org.springframework.boot.autoconfigure.AutoConfiguration.imports
```

**`application.properties`（引导，约 10 行）**

```properties
spring.application.name=agentrt
spring.config.import=\
  optional:classpath:META-INF/agentrt/agentrt-default.properties,\
  optional:classpath:META-INF/agentrt/agentrt-${agentrt.mode:standalone}.properties,\
  optional:file:${AGENTRT_CONFIG_HOME:./config}/agentrt.properties
```

说明：

- S3 启动：`agentrt.mode=standalone`（默认）或 `--agentrt.mode=standalone`
- S1 嵌入：宿主 import 链中加载 `agentrt-embedded.properties`（见 §5）
- 外置目录默认 `./config/agentrt.properties`，可用环境变量 `AGENTRT_CONFIG_HOME` 指向 `/etc/agentrt` 等

### 3.2 交付物（给第三方 / 宿主）

| 文件 | 必须 | 说明 |
|------|------|------|
| `agentrt-{version}.jar` | S1 | Maven 依赖（thin） |
| `agentrt-{version}-exec.jar` | S3 | 可执行 Fat JAR |
| `config/agentrt.properties.example` | ✅ | 外置配置模板（从 example 复制为 `agentrt.properties`） |
| `config/agentrt-standalone.properties.example` | S3 | 独立部署专用片段 |
| `config/agentrt-embedded.properties.example` | S1 | 嵌入部署专用片段 |

**不再交付** `application.yml` 作为宿主合并模板。

### 3.3 外置配置目录约定

```
/opt/agentrt/                          # 或 AGENTRT_CONFIG_HOME
├── agentrt.properties                 # 主配置（密钥、DB、LLM、dgspace 根路径等）
├── agentrt-local.properties           # 可选，profile 覆盖（对应 spring.profiles.active 中 agentrt 子 profile）
└── logs/                              # 运行时日志（由 agentrt.root-dir 派生，可配置）
```

---

## 4. 配置命名空间（`agentrt.*` 全量归拢）

### 4.1 分层结构

```properties
# ── 开关与形态 ──
agentrt.enabled=true
agentrt.mode=standalone|embedded
agentrt.root-dir=.run

# ── Web ──
agentrt.web.base-path=
agentrt.web.cors-enabled=true

# ── 存储 ──
agentrt.store=db|disk
agentrt.persistence.schema=public

# ── 数据源（S3 主库 / S1 嵌入库，Starter 自建 DataSource，不占 spring.datasource）──
agentrt.datasource.url=jdbc:postgresql://...
agentrt.datasource.username=
agentrt.datasource.password=
agentrt.datasource.driver-class-name=org.postgresql.Driver
agentrt.datasource.pool.maximum-pool-size=20

# ── JPA（仅 AgentRT 实体，S1 不影响宿主 JPA）──
agentrt.jpa.hibernate.ddl-auto=update
agentrt.jpa.show-sql=false

# ── LLM / Provider ──
agentrt.default-agent=build
agentrt.model=wxp-dashscope/glm-5.1
agentrt.language=zh
agentrt.enabled-providers=wxp-dashscope,wxp-copilot
agentrt.provider.wxp-dashscope.name=DashScope
agentrt.provider.wxp-dashscope.options.base-url=https://...
agentrt.provider.wxp-dashscope.options.api-key=${DASHSCOPE_API_KEY}

# ── MCP Client（连宿主 MCP 等）──
agentrt.mcp.servers.mdt.url=http://127.0.0.1:8091/mcp

# ── MCP Server（AgentRT 自带 MCP 端点，S1 可与宿主 /mcp 并存）──
agentrt.mcp-server.enabled=true
agentrt.mcp-server.endpoint=/mcp

# ── 数字空间（Skills / MCP / A2UI / Agent 等资源根，替代 legacy bundles）──
# 详见 docs/设计方案/数字空间.md
agentrt.dgspace.repo-root=/path/to/dgspace
agentrt.dgspace.sync.git-enabled=false
agentrt.dgspace.sync.pull-interval=300
agentrt.dgspace.sync.cache-ttl=3600
agentrt.dgspace.repos.system.enabled=true
agentrt.dgspace.repos.system.local=system
agentrt.dgspace.repos.agents.enabled=true
agentrt.dgspace.repos.agents.local=agents
agentrt.dgspace.repos.doppel.enabled=true
agentrt.dgspace.repos.doppel.local=doppel

# ── REST Catalog（数据面：{repo-root}/system/rest，可选）──
agentrt.rest.enabled=true
agentrt.rest.consul.enabled=true
agentrt.rest.consul.host=172.16.9.104
agentrt.rest.consul.port=8500

# ── 记忆 / 压缩 / 稳定性 / 任务 / 权限 等（原 YAML 顶层键全部迁入）──
agentrt.memory.enabled=false
agentrt.compaction.auto=true
agentrt.stability.fetch-timeout=300000
agentrt.job.enabled=false
agentrt.permission.bash.deny=rm,rm -rf

# ── MyBatis（AgentRT 自有 mapper，不占宿主 mybatis.*）──
agentrt.mybatis.mapper-locations=classpath:mapper/*.xml
```

### 4.2 旧键 → 新键对照（迁移期）

| 旧 YAML 顶层键 | 新 Properties 键 | 备注 |
|----------------|------------------|------|
| `rootDir` | `agentrt.root-dir` | |
| `deployment.*` | `agentrt.deployment.*` | cluster / standalone |
| `memory.*` | `agentrt.memory.*` | |
| `compaction.*` | `agentrt.compaction.*` | |
| `stability.*` | `agentrt.stability.*` | |
| `provider.*` | `agentrt.provider.*` | Map 结构保留 |
| `mcp.*` | `agentrt.mcp.*` | Client |
| `spring.ai.mcp.server.*` | `agentrt.mcp-server.*` | Server，脱离 spring |
| `spring.datasource.*` | `agentrt.datasource.*` | Starter 自建 DS |
| `spring.jpa.*` | `agentrt.jpa.*` | 仅 AgentRT EMF |
| `spring.ai.openai.*` | `agentrt.llm.openai.*` 或合并进 provider | 二选一，实现时定 |
| ~~`bundles[]`~~ | **已废弃** | 运行时改由 `agentrt.dgspace.*`；见 [`数字空间.md`](./数字空间.md) §1.1 |
| `enabled_providers` | `agentrt.enabled-providers` | 逗号分隔列表 |
| `default_agent` | `agentrt.default-agent` | |
| `job.*` | `agentrt.job.*` | |
| `permission.*` | `agentrt.permission.*` | |
| `dgspace.*` | `agentrt.dgspace.*` | **资源加载主入口**（system/agents/doppel 三仓） |
| `rest.*` | `agentrt.rest.*` | REST Catalog / Akso 微服务工具 |

**禁止** 在宿主配置中继续新增无 `agentrt.` 前缀的 AgentRT 键。  
**禁止** 在新配置中使用 `bundles` / `agentrt.bundles`（legacy，仅只读兼容旧 YAML，Properties 方案不暴露）。

### 4.4 数字空间 vs legacy Bundle

| 维度 | legacy `bundles[]` | `agentrt.dgspace.*`（现行） |
|------|-------------------|----------------------------|
| 资源来源 | 单路径 `path: /path/to/mdt-agt` | `{repo_root}/system`、`agents/`、`doppel/` 三仓 Scope |
| 配置项 | `id/path/enabled/priority/ui_proto` | `repo-root`、`sync.*`、`repos.*`、`auth.*` |
| MDT 场景 | 旧：`bundles[0].path=mdt-agt` | 新：业务资源放入 `agents/{agentId}/.agent/`，或 `wspace` 会话目录；`repo_root` 指向含 `system/agents/doppel` 的根 |
| 运行时 | BundleLoader 并行扫描 | **仅 dgspace Scope** 加载 Skills/MCP/A2UI |

会话级工作区仍通过 HTTP Header `X-Agentrt-Directory`（或 query `directory`）指定，通常指向 `{repo_root}` 下 `wspace/…` 或 checkout 后的 agents 目录，**不再**通过 bundles 配置项绑定。

### 4.5 与 `AgentRTProperties` 的关系

当前 `AgentRTProperties` 仅覆盖 `enabled/mode/root-dir/store/web/persistence`。  
实施时需 **扩展** 为完整配置树，或引入 `@ConfigurationProperties(prefix = "agentrt")` 子类 + `@NestedConfigurationProperty`，最终由 **单一 Binder** 写入 `AgentRTProp`（替代 `YamlBinder`）。

---

## 5. S3 独立部署

### 5.1 启动方式

```bash
java -jar agentrt-0.1.0-exec.jar \
  --spring.config.additional-location=file:/opt/agentrt/agentrt.properties
```

或使用默认 `./config/agentrt.properties`（JAR 内 import 已配置）。

### 5.2 外置 `agentrt.properties` 示例

```properties
agentrt.mode=standalone
agentrt.root-dir=/data/agentrt-run
agentrt.web.base-path=
agentrt.web.cors-enabled=true

agentrt.datasource.url=jdbc:postgresql://pg-host:5432/agttest
agentrt.datasource.username=postgres
agentrt.datasource.password=${PG_PASSWORD}

agentrt.provider.wxp-dashscope.options.api-key=${DASHSCOPE_API_KEY}
agentrt.default-agent=coordinator

agentrt.dgspace.repo-root=/data/dgspace
agentrt.dgspace.sync.git-enabled=false
agentrt.dgspace.repos.agents.enabled=true
agentrt.dgspace.repos.agents.local=agents
```

### 5.3 与 `server.port` 的关系

S3 仍可使用 Spring Boot 标准 `server.port=5700`（**唯一允许的 non-agentrt 键**，属 Spring Boot 容器，非 AgentRT 业务域）。  
可选后续收拢为 `agentrt.server.port`，由自定义 `WebServerFactoryCustomizer` 应用——**P2 可选**，首版保留 `server.port`。

---

## 6. S1 嵌入式（宿主引入）

### 6.1 宿主只需做的事

**Java**

```java
@SpringBootApplication
@EnableAgentRT
public class HostApplication { ... }
```

**`application.properties`（宿主主配置，无 AgentRT 细节）**

```properties
# 宿主业务配置
server.port=8091
spring.datasource.url=jdbc:oracle:thin:@//...
# ... 仅 MDT/HIS 自身键 ...

# 引入 AgentRT 外置配置（一行）
spring.config.import=optional:file:./config/agentrt.properties
```

**`config/agentrt.properties`（AgentRT 专用，与宿主物理分离）**

```properties
agentrt.mode=embedded
agentrt.web.base-path=/agentrt
agentrt.web.cors-enabled=false
agentrt.root-dir=/data/agentrt-run

agentrt.datasource.url=jdbc:postgresql://127.0.0.1:5432/postgres
agentrt.datasource.username=postgres
agentrt.datasource.password=${PG_PASSWORD}

agentrt.provider.wxp-dashscope.options.api-key=${DASHSCOPE_API_KEY}

agentrt.dgspace.repo-root=/data/dgspace
agentrt.dgspace.sync.git-enabled=false

agentrt.mcp.servers.mdt.url=http://127.0.0.1:8091/mcp
agentrt.job.enabled=false
agentrt.memory.enabled=false
```

### 6.2 Starter 自动完成的隔离

| 能力 | 实现要点 |
|------|----------|
| PostgreSQL 数据源 | `@ConditionalOnProperty agentrt.enabled` + `agentrt.datasource.*` → `@Primary` 仅当 S1 文档明确双 DS 策略；默认 AgentRT DS **非 Primary**，宿主 Oracle 保持 Primary |
| MyBatis | `AgentRTMyBatisAutoConfiguration` 绑定 AgentRT 专用 `SqlSessionFactory` |
| JPA | AgentRT 实体独立 `EntityManagerFactory`（`agentrt.jpa.*`） |
| HTTP 路由 | `agentrt.web.base-path=/agentrt` |
| MCP Server | 默认 `/agentrt/mcp` 或 `agentrt.mcp-server.endpoint`，与宿主 `/mcp` 分离 |

> **双数据源策略**（Oracle 宿主 + PG AgentRT）见 [`S1-S3单模块集成方案.md`](./S1-S3单模块集成方案.md) §7；本方案将 PG 连接从 `spring.datasource` 迁入 `agentrt.datasource`，宿主 **无需** 再为 AgentRT 改 Spring 全局数据源。

### 6.3 宿主「元配置」例外

宿主若需向前端下发 directory / API 基址（如 MDT `GET /agentrt-config`），应使用 **宿主自有前缀**，例如：

```properties
# 宿主域，不属于 AgentRT 运行时
# 前端 directory：指向 dgspace 下 wspace 或 agents  checkout 路径
mdt.agentrt.directory=/data/dgspace/wspace/mdt-agt
mdt.agentrt.api-base=
```

**不要** 使用 `agentrt.directory` 或与 Starter 冲突的键；Starter 不读取 `mdt.*`。  
业务资源根由 **`agentrt.dgspace.repo-root`** 配置；前端 `directory` 仅为会话级 cwd，二者职责不同。

---

## 7. 配置加载链路（目标态）

```
┌─────────────────────────────────────────────────────────────┐
│ Spring Boot Environment                                      │
│  1. application.properties（引导 import）                    │
│  2. META-INF/agentrt/agentrt-default.properties              │
│  3. META-INF/agentrt/agentrt-{mode}.properties               │
│  4. file:${AGENTRT_CONFIG_HOME}/agentrt.properties           │
│  5. 环境变量 AGENTRT_* / 标准 relaxed binding                │
└──────────────────────────┬──────────────────────────────────┘
                           │
                           ▼
┌─────────────────────────────────────────────────────────────┐
│ AgentRTConfigurationBinder（新，替代 YamlBinder）            │
│  读取 prefix=agentrt 全树 → 填充 AgentRTProp / 各 *Config   │
└──────────────────────────┬──────────────────────────────────┘
                           │
                           ▼
┌─────────────────────────────────────────────────────────────┐
│ AutoConfiguration                                          │
│  DataSource / MyBatis / WebMvc / MCP / Job …               │
└─────────────────────────────────────────────────────────────┘
```

**删除路径**：`YamlBinder` 从 classpath 读 `application.yml` 的静态初始化（`AgentRTProp` 静态块改为 lazy + Spring 注入后绑定）。

---

## 8. 实施阶段

| 阶段 | 内容 | 产出 |
|------|------|------|
| **P0** | 新增 `META-INF/agentrt/*.properties` + 引导 `application.properties`；文档与 example | 配置模板可评审 |
| **P1** | `AgentRTProperties` 扩展 + `AgentRTDataSourceAutoConfiguration`（`agentrt.datasource.*`） | 宿主不需改 `spring.datasource` |
| **P2** | `PropertiesBinder` 替代 `YamlBinder`；`AgentRTProp` 去静态 YAML 依赖 | S1 外置 properties 全量生效 |
| **P3** | 内部 `application*.yml` 全部迁移为 properties 并删除 YAML | agt2java 单格式 |
| **P4** | `agentrt.mcp-server.*`、`agentrt.jpa.*` 从 `spring.*` 脱钩 | 宿主零 spring.ai 污染 |
| **P5** | 兼容层：检测 classpath `application.yml` 时打 WARN；legacy `bundles` 只读映射到 dgspace 路径（一版后移除） | 平滑升级 |
| **P6** | MDT 等宿主试点：`config/agentrt.properties` + 移除混杂 YAML | 端到端验收 |

---

## 9. 验收标准

### 9.1 agt2java（S3）

- [ ] 仅 `application.properties` + `META-INF/agentrt/*` 即可启动
- [ ] 外置 `config/agentrt.properties` 修改 `agentrt.provider.*` 生效，无需改 JAR 内文件
- [ ] `curl /ping` 正常；会话/LLM 使用外置 DB 与 API Key

### 9.2 S1 嵌入（以 MDT 为参考）

- [ ] 宿主 `application.properties` **无** `memory.`、`provider.`、`dgspace.`、`bundles`、`spring.ai.openai` 等 AgentRT 键（AgentRT 键仅在 `config/agentrt.properties`）
- [ ] 单独 `config/agentrt.properties` 包含全部 AgentRT 配置
- [ ] `curl http://host:8091/agentrt/ping` 返回 pong
- [ ] 宿主 Oracle JPA 与 AgentRT PostgreSQL 互不影响

### 9.3 交付物

- [ ] `config/agentrt.properties.example` 与文档字段一一对应
- [ ] `release.sh s1/s3` 打包包含 example 与 README 配置章节

---

## 10. 风险与对策

| 风险 | 对策 |
|------|------|
| dgspace 三仓 + Git 结构在 properties 中项较多 | example 分块注释；复杂环境用外置 `agentrt.properties` + 文档链到 [`数字空间.md`](./数字空间.md) |
| legacy `bundles` 旧部署脚本 | P5 只读兼容 + WARN；新配置禁止写 bundles |
| 现有开发环境大量 `application-lxl.yml` | P3 前保留 YAML 兼容；profile 名映射 `application-lxl.properties` |
| 双数据源 @Primary 顺序 | 文档明确：S1 宿主 DS = Primary；AgentRT DS 用 `@Qualifier("agentrtDataSource")` 注入 |
| Spring AI 自动配置仍需 `spring.ai.openai` | P4 用 `@AutoConfigureBefore` + 条件禁用，或 `@Import` 最小化 OpenAI 自定义 Bean |

---

## 11. 附录：与 TS / agentrt.yaml 的关系

- 历史 TS 版使用 `agentrt.yaml` + `$schema`；Java 版 **不强制** 沿用该文件。
- 若需对齐，可在 P2 增加可选加载：`agentrt.legacy-yaml-path=file:./agentrt.yaml`（优先级低于 properties）。
- `$schema` 校验：**非本期**；以 Properties example + 单测绑定为准。

---

## 12. 下一步

1. **评审本设计**（命名空间、双 DS、是否保留 `server.port`）。  
2. **确认 P0–P1 排期**（先 properties 模板 + `agentrt.datasource`，再替换 YamlBinder）。  
3. **MDT 宿主改造** 作为 S1 试点，在 agt2java P1 完成后进行（单独任务，依赖本方案 §6）。
