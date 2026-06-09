# AgentRT Properties 配置迁移 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将 agt2java 配置从 classpath YAML + `YamlBinder` 双轨，迁移为 **Properties 单格式 + `agentrt.*` 统一命名空间**，支持 S3 外置 `config/agentrt.properties` 与 S1 宿主 `spring.config.import` 引入，且 **不再使用 legacy `bundles`**（资源根改由 `agentrt.dgspace.*`）。

**Architecture:** Spring Boot `Environment` 为唯一配置源；JAR 内 `application.properties` 仅做 `spring.config.import` 引导；`META-INF/agentrt/agentrt-default.properties` 提供无密钥默认值；`AgentRTConfigurationBinder` 从 `agentrt.*` 绑定到 `AgentRTProp`（替代 `YamlBinder`）；`AgentRTDataSourceAutoConfiguration` 等 AutoConfiguration 从 `agentrt.datasource.*` 等自建 Bean，不占宿主 `spring.*`。

**Tech Stack:** Java 17, Spring Boot 3.4.5, Spring `@ConfigurationProperties`, MyBatis 3.0.4, PostgreSQL

**设计依据:** [`docs/设计方案/AgentRT-Properties配置方案.md`](../../设计方案/AgentRT-Properties配置方案.md)、[`docs/设计方案/数字空间.md`](../../设计方案/数字空间.md)

**范围:** 仅 **agt2java**；MDT 宿主试点（P6）另开 plan，依赖本 plan Task 8 完成。

---

## 文件结构预览

| 路径 | 职责 |
|------|------|
| `src/main/resources/application.properties` | 引导 import（替代 fat `application.yml`） |
| `src/main/resources/META-INF/agentrt/agentrt-default.properties` | 全量默认（无密钥） |
| `src/main/resources/META-INF/agentrt/agentrt-standalone.properties` | S3 增量 |
| `src/main/resources/META-INF/agentrt/agentrt-embedded.properties` | S1 增量 |
| `config/agentrt.properties.example` | 交付模板（release 打包） |
| `autoconfigure/AgentRTConfigurationBinder.java` | Spring 启动后绑定 `AgentRTProp` |
| `autoconfigure/AgentRTDataSourceAutoConfiguration.java` | `agentrt.datasource.*` → DataSource |
| `autoconfigure/AgentRTJpaAutoConfiguration.java` | `agentrt.jpa.*` → AgentRT EMF |
| `autoconfigure/AgentRTMyBatisAutoConfiguration.java` | 绑定 AgentRT 专用 SqlSessionFactory |
| `autoconfigure/AgentRTProperties.java` | 扩展 `agentrt.*` 树（dgspace/rest/…） |
| `core/config/YamlBinder.java` | **删除**（Task 5 后） |
| `core/config/PropertiesConfigurationBinder.java` | 从 Environment 读 `agentrt.*` 并委托现有 *Binder 逻辑 |
| `core/config/AgentRTProp.java` | 去静态 YAML 初始化，改为 Spring 注入后绑定 |
| `release.sh` | s3 打包带上 `config/*.example` |

---

## Task 1: P0 — 引导 Properties 与 META-INF 默认文件

**Files:**
- Create: `agt2java/src/main/resources/application.properties`
- Create: `agt2java/src/main/resources/META-INF/agentrt/agentrt-default.properties`
- Create: `agt2java/src/main/resources/META-INF/agentrt/agentrt-standalone.properties`
- Create: `agt2java/src/main/resources/META-INF/agentrt/agentrt-embedded.properties`
- Create: `agt2java/config/agentrt.properties.example`
- Test: `agt2java/src/test/java/com/winning/ihs/agentrt/config/AgentRTConfigImportTest.java`

- [ ] **Step 1: 编写 import 验收测试**

Create `AgentRTConfigImportTest.java`:

```java
package com.winning.ihs.agentrt.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

class AgentRTConfigImportTest {

    @Test
    void bootstrapPropertiesDeclaresAgentrtImport() throws Exception {
        var resource = new ClassPathResource("application.properties");
        assertThat(resource.exists()).isTrue();
        Properties p = new Properties();
        p.load(resource.getInputStream());
        assertThat(p.getProperty("spring.config.import")).contains("META-INF/agentrt/agentrt-default.properties");
    }

    @Test
    void defaultPropertiesBindsAgentrtPrefix() throws Exception {
        var resource = new ClassPathResource("META-INF/agentrt/agentrt-default.properties");
        Properties p = new Properties();
        p.load(resource.getInputStream());
        var source = new MapConfigurationPropertySource();
        p.forEach((k, v) -> source.put(String.valueOf(k), v));
        var enabled = Binder.get(source).bind("agentrt.enabled", Boolean.class).orElse(false);
        assertThat(enabled).isTrue();
    }
}
```

- [ ] **Step 2: 运行测试确认 FAIL**

Run: `cd agt2java && mvn -Dtest=AgentRTConfigImportTest test`  
Expected: FAIL（文件不存在）

- [ ] **Step 3: 创建 `application.properties`**

```properties
spring.application.name=agentrt
spring.config.import=\
  optional:classpath:META-INF/agentrt/agentrt-default.properties,\
  optional:classpath:META-INF/agentrt/agentrt-${agentrt.mode:standalone}.properties,\
  optional:file:${AGENTRT_CONFIG_HOME:./config}/agentrt.properties
```

- [ ] **Step 4: 创建 `agentrt-default.properties`（节选，无密钥）**

从现有 `application.yml` 迁移默认值，**全部加 `agentrt.` 前缀**；**不含 `bundles`**。至少包含：

```properties
agentrt.enabled=true
agentrt.mode=standalone
agentrt.root-dir=.run
agentrt.store=db
agentrt.web.base-path=
agentrt.web.cors-enabled=true
agentrt.persistence.schema=public
agentrt.default-agent=build
agentrt.language=en
agentrt.memory.enabled=false
agentrt.job.enabled=false
agentrt.dgspace.sync.git-enabled=false
agentrt.dgspace.sync.pull-interval=300
agentrt.rest.enabled=false
agentrt.mybatis.mapper-locations=classpath:mapper/*.xml
```

`agentrt-standalone.properties` / `agentrt-embedded.properties` 仅放 mode 差异：

```properties
# agentrt-embedded.properties
agentrt.mode=embedded
agentrt.web.base-path=/agentrt
agentrt.web.cors-enabled=false
```

- [ ] **Step 5: 创建 `config/agentrt.properties.example`**

与设计文档 §5.2 / §6.1 一致，含 `agentrt.dgspace.repo-root` 示例，**无 bundles 段**。

- [ ] **Step 6: 运行测试 PASS**

Run: `cd agt2java && mvn -Dtest=AgentRTConfigImportTest test`  
Expected: PASS

- [ ] **Step 7: 暂保留 `application.yml`**

本 Task **不删除** YAML，避免破坏现有 dev；Task 6 再删。在 `application.yml` 首行加注释：`# DEPRECATED: 迁移至 application.properties + META-INF/agentrt/*`

---

## Task 2: P1 — `agentrt.datasource.*` AutoConfiguration

**Files:**
- Create: `agt2java/src/main/java/com/winning/ihs/agentrt/autoconfigure/AgentRTDataSourceAutoConfiguration.java`
- Modify: `agt2java/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/autoconfigure/AgentRTProperties.java`（增加 `Datasource` 嵌套类）
- Test: `agt2java/src/test/java/com/winning/ihs/agentrt/autoconfigure/AgentRTDataSourceAutoConfigurationTest.java`

- [ ] **Step 1: 扩展 `AgentRTProperties.Datasource`**

```java
public static class Datasource {
    private String url;
    private String username;
    private String password;
    private String driverClassName = "org.postgresql.Driver";
    private int maximumPoolSize = 20;
    // getters/setters
}
```

- [ ] **Step 2: 编写 DataSource 条件装配测试**

```java
@SpringBootTest(classes = {AgentRTDataSourceAutoConfiguration.class, AgentRTProperties.class})
@TestPropertySource(properties = {
    "agentrt.enabled=true",
    "agentrt.datasource.url=jdbc:postgresql://127.0.0.1:5432/test",
    "agentrt.datasource.username=u",
    "agentrt.datasource.password=p"
})
class AgentRTDataSourceAutoConfigurationTest {
    @Autowired @Qualifier("agentrtDataSource") DataSource ds;
    @Test
    void createsAgentrtDataSource() throws Exception {
        assertThat(ds.getConnection()).isNotNull();
    }
}
```

（测试需 Testcontainers 或 H2 替身时改用 `@MockBean` 验证 Bean 存在即可，首版可只 assert Bean 非 null。）

- [ ] **Step 3: 实现 `AgentRTDataSourceAutoConfiguration`**

```java
@AutoConfiguration
@ConditionalOnProperty(prefix = "agentrt", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(AgentRTProperties.class)
public class AgentRTDataSourceAutoConfiguration {

    @Bean(name = "agentrtDataSource")
    @ConditionalOnProperty(prefix = "agentrt.datasource", name = "url")
    public DataSource agentrtDataSource(AgentRTProperties properties) {
        AgentRTProperties.Datasource cfg = properties.getDatasource();
        HikariDataSource ds = new HikariDataSource();
        ds.setJdbcUrl(cfg.getUrl());
        ds.setUsername(cfg.getUsername());
        ds.setPassword(cfg.getPassword());
        ds.setDriverClassName(cfg.getDriverClassName());
        ds.setMaximumPoolSize(cfg.getMaximumPoolSize());
        ds.setPoolName("AgentRTHikariPool");
        ds.setInitializationFailTimeout(-1);
        return ds;
    }
}
```

**S3 独立进程：** 当无宿主 DS 时，额外提供 `@Primary @Bean(name = "dataSource")` 委托 `agentrtDataSource`（`@ConditionalOnMissingBean(DataSource.class)`）。

**S1 嵌入：** 不标记 `@Primary`，宿主 Oracle 保持 Primary。

- [ ] **Step 4: 注册到 `AutoConfiguration.imports`**

- [ ] **Step 5: 运行测试 + 现有 `AgentRTMyBatisAutoConfigurationTest` 回归**

Run: `cd agt2java && mvn -Dtest=AgentRTDataSourceAutoConfigurationTest,AgentRTAutoConfigurationTest test`

---

## Task 3: P1 — MyBatis / JPA 绑定 AgentRT 专用 DS

**Files:**
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/autoconfigure/AgentRTMyBatisAutoConfiguration.java`
- Create: `agt2java/src/main/java/com/winning/ihs/agentrt/autoconfigure/AgentRTJpaAutoConfiguration.java`
- Test: `agt2java/src/test/java/com/winning/ihs/agentrt/autoconfigure/AgentRTMyBatisDataSourceTest.java`

- [ ] **Step 1: MyBatis 改用 `@Qualifier("agentrtDataSource")`**

```java
@AutoConfiguration(after = AgentRTDataSourceAutoConfiguration.class)
@MapperScan(
    basePackages = "com.winning.ihs.agentrt.base.mapper",
    sqlSessionFactoryRef = "agentrtSqlSessionFactory"
)
public class AgentRTMyBatisAutoConfiguration {

    @Bean(name = "agentrtSqlSessionFactory")
    @ConditionalOnBean(name = "agentrtDataSource")
    public SqlSessionFactory agentrtSqlSessionFactory(
            @Qualifier("agentrtDataSource") DataSource dataSource) throws Exception {
        SqlSessionFactoryBean factory = new SqlSessionFactoryBean();
        factory.setDataSource(dataSource);
        factory.setMapperLocations(new PathMatchingResourcePatternResolver()
            .getResources("classpath:mapper/*.xml"));
        return factory.getObject();
    }
}
```

- [ ] **Step 2: JPA 独立 EMF（`agentrt.jpa.*`）**

`AgentRTJpaAutoConfiguration`：`entityManagerFactoryRef = "agentrtEntityManagerFactory"`，packages = `com.winning.ihs.agentrt.base.model`，DataSource = `agentrtDataSource`。

- [ ] **Step 3: 测试 Mapper 注入不再依赖 `spring.datasource`**

Run: `mvn -Dtest=AgentRTMyBatisDataSourceTest test`

---

## Task 4: P2 — `PropertiesConfigurationBinder` 替代 `YamlBinder`

**Files:**
- Create: `agt2java/src/main/java/com/winning/ihs/agentrt/core/config/PropertiesConfigurationBinder.java`
- Create: `agt2java/src/main/java/com/winning/ihs/agentrt/autoconfigure/AgentRTConfigurationBinder.java`
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/core/config/AgentRTProp.java`
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/autoconfigure/AgentRTPropBridge.java`
- Test: `agt2java/src/test/java/com/winning/ihs/agentrt/config/PropertiesConfigurationBinderTest.java`

- [ ] **Step 1: 编写绑定测试（dgspace，无 bundles）**

```java
@Test
void bindsDgspaceFromAgentrtPrefix() {
    var env = new MockEnvironment()
        .withProperty("agentrt.dgspace.repo-root", "/tmp/dgspace")
        .withProperty("agentrt.dgspace.sync.git-enabled", "false");
    AgentRTProp props = new AgentRTProp(false);
    PropertiesConfigurationBinder.bind(env, props);
    assertThat(props.getDgSpace().getRepoRoot()).isEqualTo("/tmp/dgspace");
    assertThat(props.getDgSpace().getSync().isGitEnabled()).isFalse();
}
```

- [ ] **Step 2: 实现 `PropertiesConfigurationBinder`**

策略：
1. 从 `Environment` 收集所有 `agentrt.*` 键；
2. 去掉 `agentrt.` 前缀得到 logical key（`dgspace.repo-root` → 嵌套 Map）；
3. 复用现有 `InfraConfigBinder` / `ExtendedConfigBinder.bindDgSpace` 等（传入 Map 结构）；
4. **`bindBundles` 不再调用**；若检测到 `agentrt.bundles` 或 YAML `bundles:`，打 WARN 并忽略。

- [ ] **Step 3: 改造 `AgentRTProp` 构造**

```java
private AgentRTProp(boolean loadFromYaml) {
    if (loadFromYaml) {
        YamlBinder.bind(this); // 过渡 Task 5 前保留
    }
}
public static AgentRTProp createEmpty() { return new AgentRTProp(false); }
```

静态块改为：

```java
public static final AgentRTProp INSTANCE = AgentRTProp.createEmpty();
```

- [ ] **Step 4: `AgentRTConfigurationBinder` 在 `@PostConstruct` 绑定**

```java
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AgentRTConfigurationBinder {
    public AgentRTConfigurationBinder(Environment env, AgentRTProperties springProps) {
        PropertiesConfigurationBinder.bind(env, AgentRTProp.INSTANCE);
        AgentRTPropBridge.syncToLegacyProp(springProps);
    }
}
```

- [ ] **Step 5: 运行测试**

Run: `mvn -Dtest=PropertiesConfigurationBinderTest,AgentRTPropertiesTest test`

---

## Task 5: P2 — 移除 `YamlBinder` 静态 classpath 加载

**Files:**
- Delete: `agt2java/src/main/java/com/winning/ihs/agentrt/core/config/YamlBinder.java`
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/core/config/ExtendedConfigBinder.java`（删除或 `@Deprecated bindBundles`）
- Test: 全量 `mvn test` 回归

- [ ] **Step 1: 确认无测试依赖 classpath `application.yml` 静态初始化**

Run: `rg "YamlBinder" agt2java/src`

- [ ] **Step 2: 删除 `YamlBinder.java`，清理 `AgentRTProp` 中 YAML 分支**

- [ ] **Step 3: 全量测试**

Run: `cd agt2java && mvn test`  
Expected: BUILD SUCCESS

---

## Task 6: P3 — 内部 profile YAML → Properties

**Files:**
- Create: `agt2java/src/main/resources/application-lxl.properties`（等 profile）
- Delete: `agt2java/src/main/resources/application.yml` 及 `application-*.yml`
- Modify: `agt2java/src/test/resources/application-test.properties`（若存在 yml 则同步）
- Modify: `agt2java/docs/设计方案/AgentRT-Properties配置方案.md`（状态 → 实施中）

- [ ] **Step 1: 逐 profile 迁移**

| 旧文件 | 新文件 | 说明 |
|--------|--------|------|
| `application-lxl.yml` | `application-lxl.properties` | dev PG、`agentrt.dgspace.repo-root` |
| `application-local.yml` | `application-local.properties` | |
| `application-remote.yml` | `application-remote.properties` | |
| `application-tianchw.yml` | `application-tianchw.properties` | |

`spring.profiles.active=lxl` 保留在 `application.properties`。

迁移规则：**所有 AgentRT 键加 `agentrt.` 前缀**；`dgspace:` → `agentrt.dgspace.`；删除 `bundles:` 段。

- [ ] **Step 2: 删除全部 `application*.yml`**

- [ ] **Step 3: 本地启动验收**

Run: `./devctl.sh restart agt2java`（或 `mvn spring-boot:run`）  
Expected: `Started AgentRTApplication`，`curl /ping` → pong

---

## Task 7: P4 — 脱离 `spring.ai` / `spring.jpa` / `spring.datasource`

**Files:**
- Create: `agt2java/src/main/java/com/winning/ihs/agentrt/autoconfigure/AgentRTAiAutoConfiguration.java`
- Create: `agt2java/src/main/java/com/winning/ihs/agentrt/autoconfigure/AgentRTMcpServerAutoConfiguration.java`
- Modify: `META-INF/agentrt/agentrt-default.properties`

- [ ] **Step 1: LLM 配置迁入 `agentrt.llm.openai.*`**

```properties
agentrt.llm.openai.api-key=${DASHSCOPE_API_KEY:}
agentrt.llm.openai.base-url=https://dashscope.aliyuncs.com/compatible-mode/v1
agentrt.llm.openai.chat.options.model=glm-5.1
```

`AgentRTAiAutoConfiguration`：在 `@PostConstruct` 将上述值写入 Spring AI 所需的 `Environment` 或自定义 `OpenAiApi` Bean（**不**要求宿主配置 `spring.ai.openai`）。

- [ ] **Step 2: MCP Server 迁入 `agentrt.mcp-server.*`**

```properties
agentrt.mcp-server.enabled=true
agentrt.mcp-server.name=agentrt-mcp-server
agentrt.mcp-server.endpoint=/mcp
```

S1 嵌入且 `agentrt.web.base-path=/agentrt` 时，实际端点为 `/agentrt/mcp`（沿用现有 `WebMvcConfigurer` 前缀逻辑）。

- [ ] **Step 3: 禁用 Boot 对 AgentRT 包的默认 DS/JPA 自动配置（S1 场景）**

`AgentRTAutoConfiguration` 增加：

```java
@AutoConfigureBefore({DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class})
```

并在 `agentrt.mode=embedded` 时排除 Boot 默认 DS 自动使用（宿主自带 DS 时）。

- [ ] **Step 4: 测试独立启动不依赖 `application.yml` 中 spring 段**

Run: `mvn -Dtest=AgentRTStandaloneSmokeTest test`（新建：仅 properties 启动上下文）

---

## Task 8: P5 — Legacy 兼容与交付物

**Files:**
- Modify: `agt2java/release.sh`
- Create: `agt2java/config/agentrt-standalone.properties.example`
- Create: `agt2java/config/agentrt-embedded.properties.example`
- Modify: `agt2java/docs/设计方案/S1-S3单模块集成方案.md`（链到新 plan）

- [ ] **Step 1: release.sh 打包 example**

`s3` / `s1` 目标将 `config/*.example` 复制到 `dist/config/`。

- [ ] **Step 2: Legacy YAML 检测（可选一版）**

若启动参数含 `spring.config.additional-location=*.yml` 且含 `bundles:`，日志 WARN：

```
legacy bundles 已废弃，请改用 agentrt.dgspace.repo-root，见 AgentRT-Properties配置方案.md
```

- [ ] **Step 3: 更新 S1-S3 集成文档**

S1 宿主配置示例改为 properties + `spring.config.import`，删除 bundles 示例。

---

## Task 9: 验收与文档

**Files:**
- Modify: `agt2java/docs/testcase/s1-s3-integration.md`
- Create: `agt2java/docs/testcase/agentrt-properties-config.md`

- [ ] **Step 1: 编写验收清单**

| 项 | 命令 / 期望 |
|----|-------------|
| S3 仅 properties 启动 | `java -jar *-exec.jar` + 外置 `config/agentrt.properties` |
| 外置覆盖 dgspace | 改 `agentrt.dgspace.repo-root` 后重启，日志路径变化 |
| 无 bundles | 配置中无 `bundles` 键，启动无 ERROR |
| S3 ping | `curl http://127.0.0.1:5700/ping` |
| 单测 | `mvn test` BUILD SUCCESS |

- [ ] **Step 2: agentrt-verify 浏览器回归（S3）**

按 `.agents/skills/agentrt-verify`：restart → 新建会话 → 发消息。

---

## 依赖与顺序

```
Task 1 (P0 模板)
  → Task 2 (datasource)
  → Task 3 (mybatis/jpa)
  → Task 4 (PropertiesBinder)
  → Task 5 (删 YamlBinder)
  → Task 6 (删内部 yml)
  → Task 7 (spring.* 脱钩)
  → Task 8 (交付)
  → Task 9 (验收)
```

**可并行：** Task 2 与 Task 4 设计可重叠，但 **Task 4 依赖 Task 2 的 Environment 中已有 `agentrt.datasource.*` 样例**。

---

## 不在本 plan 范围（后续）

| 项 | 说明 |
|----|------|
| MDT 宿主 `config/agentrt.properties` | 单独 plan：`2026-06-09-mdt-agentrt-embed.properties.md` |
| chatmsg 前端 Vite 代理 | 去掉 `/agentrt` rewrite |
| `agentrt.server.port` 收拢 | 设计 P2 可选，暂不实施 |
| `$schema` / agentrt.yaml | 非本期 |

---

## Spec 覆盖自检

| 设计 § | Task |
|--------|------|
| §3 文件布局 | Task 1, 8 |
| §4 `agentrt.*` 命名空间 | Task 4, 6 |
| §4.4 dgspace 替代 bundles | Task 4, 6 |
| §5 S3 外置 properties | Task 1, 9 |
| §6 S1 import（agt2java 侧） | Task 2, 3, 7 |
| §7 加载链路 | Task 4, 5 |
| §9 验收 | Task 9 |

---

## 执行方式

Plan 已保存至 `agt2java/docs/superpowers/plans/2026-06-09-agentrt-properties-config.md`。

**两种执行方式：**

1. **Subagent-Driven（推荐）** — 每 Task 派发 subagent，Task 间人工/Agent Review  
2. **Inline Execution** — 本会话按 Task 1→9 连续实施，Task 5/6/7 后做 checkpoint

**请选择执行方式。**
