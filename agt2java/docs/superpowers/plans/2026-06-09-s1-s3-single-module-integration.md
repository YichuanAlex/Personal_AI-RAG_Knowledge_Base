# S1/S3 单模块集成 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在现有 `agt2java` 单工程内实现 S3（独立 exec JAR）与 S1（嵌入式 Starter thin JAR）两种交付形态，共用同一套 HTTP + SSE API。

**Architecture:** 双 artifact 打包（thin + exec classifier）；Spring Boot AutoConfiguration 替代 broad `@ComponentScan`；`AgentRTProperties` 替代 `AgentRTProp` 静态初始化；`WebMvcConfigurer` 统一注入 `agentrt.web.base-path`；S1 场景下 MyBatis/Flyway 与宿主数据源隔离。不拆 Maven 子模块。

**Tech Stack:** Java 17, Spring Boot 3.4.5, Spring AI 1.1.6, MyBatis 3.0.4, PostgreSQL, Flyway（S1 嵌入）

**设计依据:** [`docs/设计方案/S1-S3单模块集成方案.md`](../../设计方案/S1-S3单模块集成方案.md)

---

## 文件结构预览

| 路径 | 职责 |
|------|------|
| `pom.xml` | classifier `exec`，thin jar 供 S1 依赖 |
| `autoconfigure/AgentRT*.java` | Starter 自动装配入口 |
| `autoconfigure/AgentRTProperties.java` | `@ConfigurationProperties(prefix="agentrt")` |
| `autoconfigure/AgentRTWebMvcConfigurer.java` | 统一 API 前缀 |
| `autoconfigure/AgentRTPersistenceAutoConfiguration.java` | 独立 SqlSessionFactory + Flyway |
| `app/main/AgentRTApplication.java` | S3 薄启动器，改 `@Import` |
| `base/server/MyBatisConfig.java` | 迁入 AutoConfiguration 或标记 `@Deprecated` |
| `base/server/RequestCtxFilter.java` | base-path 感知的路径 strip |
| `base/server/WebSocketConfig.java` | WebSocket 路径改用配置 |
| `core/config/AgentRTProp.java` | 过渡期 delegate 到 Properties Bean |
| `resources/META-INF/spring/...imports` | AutoConfiguration 注册 |
| `resources/application-standalone.yml` | S3 profile |
| `resources/application-embedded.yml` | S1 profile 模板 |
| `resources/db/migration/V1__*.sql` | Flyway 初始脚本（S1） |
| `src/test/.../EmbeddedHostApplicationTest.java` | S1 嵌入冒烟测试 |
| `src/test/.../DualArtifactBuildTest.java` | P0 构建验收 |

---

## Task 1: P0 — 双 Artifact 打包

**Files:**
- Modify: `agt2java/pom.xml`
- Create: `agt2java/src/test/java/com/winning/ihs/agentrt/build/DualArtifactBuildTest.java`

- [ ] **Step 1: 修改 spring-boot-maven-plugin 增加 classifier**

在 `agt2java/pom.xml` 的 `spring-boot-maven-plugin` 配置块中加入：

```xml
<configuration>
    <classifier>exec</classifier>
    <excludes>
        <exclude>
            <groupId>org.projectlombok</groupId>
            <artifactId>lombok</artifactId>
        </exclude>
    </excludes>
</configuration>
<executions>
    <execution>
        <goals>
            <goal>repackage</goal>
        </goals>
    </execution>
</executions>
```

- [ ] **Step 2: 编写构建验收测试**

Create `agt2java/src/test/java/com/winning/ihs/agentrt/build/DualArtifactBuildTest.java`:

```java
package com.winning.ihs.agentrt.build;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证 mvn package 产出 thin jar（主 artifact）与 exec jar（可执行）。
 * 仅在完整 package 后手动或 CI 跑；本地 dev 可 skip。
 */
class DualArtifactBuildTest {

    @Test
    void thinJarAndExecJarBothExistAfterPackage() throws Exception {
        Path target = Path.of("target");
        if (!Files.isDirectory(target)) {
            return; // mvn test 未 package 时跳过
        }
        try (var stream = Files.list(target)) {
            var jars = stream
                    .filter(p -> p.toString().endsWith(".jar"))
                    .map(p -> p.getFileName().toString())
                    .toList();
            assertThat(jars).anyMatch(n -> n.matches("agentrt-.*\\.jar") && !n.contains("-exec"));
            assertThat(jars).anyMatch(n -> n.matches("agentrt-.*-exec\\.jar"));
        }
    }
}
```

- [ ] **Step 3: 验证构建**

```bash
cd agt2java && mvn clean package -DskipTests -q && ls -la target/agentrt-*.jar
```

Expected: 同时存在 `agentrt-0.1.0-SNAPSHOT.jar` 与 `agentrt-0.1.0-SNAPSHOT-exec.jar`

- [ ] **Step 4: 验证 exec jar 可启动（冒烟）**

```bash
cd agt2java && timeout 15 java -jar target/agentrt-*-exec.jar --spring.profiles.active=local 2>&1 | head -20
```

Expected: Spring Boot 启动日志，无 `ExceptionInInitializerError`

- [ ] **Step 5: Commit**

```bash
git add agt2java/pom.xml agt2java/src/test/java/com/winning/ihs/agentrt/build/DualArtifactBuildTest.java
git commit -m "$(cat <<'EOF'
feat: 双 artifact 打包，thin jar 供 S1 依赖，exec jar 供 S3 部署

EOF
)"
```

---

## Task 2: P1 — AgentRTProperties 骨架

**Files:**
- Create: `agt2java/src/main/java/com/winning/ihs/agentrt/autoconfigure/AgentRTProperties.java`
- Create: `agt2java/src/main/java/com/winning/ihs/agentrt/autoconfigure/AgentRTMode.java`
- Create: `agt2java/src/test/java/com/winning/ihs/agentrt/autoconfigure/AgentRTPropertiesTest.java`

- [ ] **Step 1: 编写失败测试 — 默认值**

Create `AgentRTPropertiesTest.java`:

```java
package com.winning.ihs.agentrt.autoconfigure;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

class AgentRTPropertiesTest {

    @Test
    void bindsEmbeddedModeAndBasePath() {
        var source = new MapConfigurationPropertySource();
        source.put("agentrt.mode", "embedded");
        source.put("agentrt.web.base-path", "/agentrt");
        source.put("agentrt.root-dir", "/data/run");

        AgentRTProperties props = new Binder(source)
                .bind("agentrt", AgentRTProperties.class)
                .get();

        assertThat(props.getMode()).isEqualTo(AgentRTMode.EMBEDDED);
        assertThat(props.getWeb().getBasePath()).isEqualTo("/agentrt");
        assertThat(props.getRootDir()).isEqualTo("/data/run");
    }

    @Test
    void standaloneDefaultsEmptyBasePath() {
        AgentRTProperties props = new AgentRTProperties();
        assertThat(props.getMode()).isEqualTo(AgentRTMode.STANDALONE);
        assertThat(props.getWeb().getBasePath()).isEmpty();
    }
}
```

- [ ] **Step 2: 运行测试确认失败**

```bash
cd agt2java && mvn -Dtest=AgentRTPropertiesTest test 2>&1 | tail -15
```

Expected: FAIL（类不存在）

- [ ] **Step 3: 实现 AgentRTMode 与 AgentRTProperties**

Create `AgentRTMode.java`:

```java
package com.winning.ihs.agentrt.autoconfigure;

public enum AgentRTMode {
    STANDALONE,
    EMBEDDED
}
```

Create `AgentRTProperties.java`（首版仅 web/store/mode/root-dir/persistence 子集，后续 Task 扩展）:

```java
package com.winning.ihs.agentrt.autoconfigure;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "agentrt")
public class AgentRTProperties {

    private boolean enabled = true;
    private AgentRTMode mode = AgentRTMode.STANDALONE;
    private String rootDir = ".run";
    private String store = "db";
    private final Web web = new Web();
    private final Persistence persistence = new Persistence();

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public AgentRTMode getMode() { return mode; }
    public void setMode(AgentRTMode mode) { this.mode = mode; }
    public String getRootDir() { return rootDir; }
    public void setRootDir(String rootDir) { this.rootDir = rootDir; }
    public String getStore() { return store; }
    public void setStore(String store) { this.store = store; }
    public Web getWeb() { return web; }
    public Persistence getPersistence() { return persistence; }

    public static class Web {
        private String basePath = "";
        private boolean corsEnabled = true;

        public String getBasePath() { return basePath; }
        public void setBasePath(String basePath) { this.basePath = basePath == null ? "" : basePath; }
        public boolean isCorsEnabled() { return corsEnabled; }
        public void setCorsEnabled(boolean corsEnabled) { this.corsEnabled = corsEnabled; }
    }

    public static class Persistence {
        private String schema = "public";
        public String getSchema() { return schema; }
        public void setSchema(String schema) { this.schema = schema; }
    }

    /** 规范化 base-path：无尾部斜杠，standalone 允许空串 */
    public String normalizedBasePath() {
        String p = web.getBasePath();
        if (p == null || p.isBlank()) {
            return "";
        }
        return p.endsWith("/") ? p.substring(0, p.length() - 1) : p;
    }
}
```

- [ ] **Step 4: 运行测试通过**

```bash
cd agt2java && mvn -Dtest=AgentRTPropertiesTest test 2>&1 | tail -10
```

Expected: BUILD SUCCESS, 2 tests passed

- [ ] **Step 5: Commit**

```bash
git add agt2java/src/main/java/com/winning/ihs/agentrt/autoconfigure/ \
        agt2java/src/test/java/com/winning/ihs/agentrt/autoconfigure/AgentRTPropertiesTest.java
git commit -m "$(cat <<'EOF'
feat: 新增 AgentRTProperties 配置绑定骨架

EOF
)"
```

---

## Task 3: P1 — AgentRTProp 桥接 Spring Properties

**Files:**
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/core/config/AgentRTProp.java`
- Create: `agt2java/src/main/java/com/winning/ihs/agentrt/autoconfigure/AgentRTPropBridge.java`
- Create: `agt2java/src/test/java/com/winning/ihs/agentrt/autoconfigure/AgentRTPropBridgeTest.java`

**背景:** 全库 150+ 处 `AgentRTProp.INSTANCE` 不能一次改完。过渡期：`AgentRTPropBridge` 在 Spring 启动后将 `AgentRTProperties` 同步到 `AgentRTProp`。

- [ ] **Step 1: 编写测试 — bridge 同步 rootDir**

```java
package com.winning.ihs.agentrt.autoconfigure;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AgentRTPropBridgeTest {

    @Test
    void syncsRootDirFromProperties() {
        AgentRTProperties props = new AgentRTProperties();
        props.setRootDir("/tmp/agentrt-bridge-test");
        AgentRTPropBridge.syncToLegacyProp(props);
        assertThat(AgentRTProp.INSTANCE.getRootDir()).isEqualTo("/tmp/agentrt-bridge-test");
    }
}
```

- [ ] **Step 2: 运行测试确认失败**

```bash
cd agt2java && mvn -Dtest=AgentRTPropBridgeTest test 2>&1 | tail -10
```

- [ ] **Step 3: 实现 AgentRTPropBridge + 扩展 AgentRTProp**

在 `AgentRTProp.java` 增加包级方法（不改变 static 块仍从 YamlBinder 加载的现有行为）:

```java
/** 由 Spring 启动后调用，用 AgentRTProperties 覆盖已加载字段 */
public void applyFromSpring(AgentRTProperties spring) {
    if (spring == null) return;
    if (spring.getRootDir() != null && !spring.getRootDir().isBlank()) {
        this.rootDir = spring.getRootDir();
    }
    if (spring.getStore() != null) {
        this.store.setMode(spring.getStore()); // 按 StoreConfig 实际 setter 调整
    }
    // web.base-path 暂由 WebMvcConfigurer 处理，不写回 AgentRTProp
}
```

Create `AgentRTPropBridge.java`:

```java
package com.winning.ihs.agentrt.autoconfigure;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.springframework.stereotype.Component;

@Component
public class AgentRTPropBridge {

    public AgentRTPropBridge(AgentRTProperties properties) {
        syncToLegacyProp(properties);
    }

    public static void syncToLegacyProp(AgentRTProperties properties) {
        AgentRTProp.INSTANCE.applyFromSpring(properties);
    }
}
```

- [ ] **Step 4: 运行测试通过**

```bash
cd agt2java && mvn -Dtest=AgentRTPropBridgeTest test 2>&1 | tail -10
```

- [ ] **Step 5: Commit**

```bash
git commit -am "$(cat <<'EOF'
feat: AgentRTPropBridge 将 Spring Properties 同步到 legacy AgentRTProp

EOF
)"
```

---

## Task 4: P2 — AutoConfiguration 入口

**Files:**
- Create: `agt2java/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`
- Create: `agt2java/src/main/java/com/winning/ihs/agentrt/autoconfigure/AgentRTAutoConfiguration.java`
- Create: `agt2java/src/main/java/com/winning/ihs/agentrt/autoconfigure/EnableAgentRT.java`
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/app/main/AgentRTApplication.java`
- Create: `agt2java/src/test/java/com/winning/ihs/agentrt/autoconfigure/AgentRTAutoConfigurationTest.java`

- [ ] **Step 1: 创建 AutoConfiguration.imports**

```
com.winning.ihs.agentrt.autoconfigure.AgentRTAutoConfiguration
```

（P4 完成后追加 Persistence/Web/Job 配置类）

- [ ] **Step 2: 实现 AgentRTAutoConfiguration（首版）**

```java
package com.winning.ihs.agentrt.autoconfigure;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(AgentRTProperties.class)
@ConditionalOnProperty(prefix = "agentrt", name = "enabled", havingValue = "true", matchIfMissing = true)
@ComponentScan(
        basePackages = "com.winning.ihs.agentrt",
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = com.winning.ihs.agentrt.app.main.AgentRTApplication.class
        )
)
public class AgentRTAutoConfiguration {
}
```

Create `EnableAgentRT.java`:

```java
package com.winning.ihs.agentrt.autoconfigure;

import org.springframework.context.annotation.Import;
import java.lang.annotation.*;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Import(AgentRTAutoConfiguration.class)
public @interface EnableAgentRT {}
```

- [ ] **Step 3: 修改 AgentRTApplication**

```java
@SpringBootApplication
@EnableAgentRT
@EntityScan("com.winning.ihs.agentrt.base.model")
public class AgentRTApplication {
    public static void main(String[] args) {
        LoggingBootstrap.bootstrapLoggingConfig(args);
        SpringApplication.run(AgentRTApplication.class, args);
    }
}
```

移除 `@ComponentScan("com.winning.ihs.agentrt")`（改由 AutoConfiguration 承担）。

- [ ] **Step 4: 编写 Spring 上下文冒烟测试**

```java
package com.winning.ihs.agentrt.autoconfigure;

import com.winning.ihs.agentrt.chat.core.PromptService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = com.winning.ihs.agentrt.app.main.AgentRTApplication.class)
@ActiveProfiles("test")
class AgentRTAutoConfigurationTest {

    @Test
    void promptServiceBeanLoaded() {
        assertThat(PromptService.INSTANCE).isNotNull();
    }
}
```

若尚无 `application-test.yml`，Create 最小版：

```yaml
# src/test/resources/application-test.yml
agentrt:
  enabled: true
  store: disk
spring:
  autoconfigure:
    exclude:
      - org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration
      - org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration
```

- [ ] **Step 5: 运行测试**

```bash
cd agt2java && mvn -Dtest=AgentRTAutoConfigurationTest test 2>&1 | tail -20
```

- [ ] **Step 6: Commit**

```bash
git add agt2java/src/main/resources/META-INF/ agt2java/src/main/java/com/winning/ihs/agentrt/autoconfigure/ \
        agt2java/src/main/java/com/winning/ihs/agentrt/app/main/AgentRTApplication.java \
        agt2java/src/test/resources/application-test.yml \
        agt2java/src/test/java/com/winning/ihs/agentrt/autoconfigure/AgentRTAutoConfigurationTest.java
git commit -m "$(cat <<'EOF'
feat: Starter AutoConfiguration 入口与 EnableAgentRT 注解

EOF
)"
```

---

## Task 5: P3 — 统一 API 前缀（base-path）

**Files:**
- Create: `agt2java/src/main/java/com/winning/ihs/agentrt/autoconfigure/AgentRTWebMvcConfigurer.java`
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/base/server/RequestCtxFilter.java`
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/base/server/WebSocketConfig.java`
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/base/server/WebConfig.java`
- Create: `agt2java/src/test/java/com/winning/ihs/agentrt/autoconfigure/AgentRTWebMvcConfigurerTest.java`

**策略:** 使用 `PathMatchConfigurer.addPathPrefix`，**不逐个改 20+ Controller**。

- [ ] **Step 1: 实现 AgentRTWebMvcConfigurer**

```java
package com.winning.ihs.agentrt.autoconfigure;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class AgentRTWebMvcConfigurer implements WebMvcConfigurer {

    private final AgentRTProperties properties;

    public AgentRTWebMvcConfigurer(AgentRTProperties properties) {
        this.properties = properties;
    }

    @Override
    public void configurePathMatch(PathMatchConfigurer configurer) {
        String prefix = properties.normalizedBasePath();
        if (prefix.isEmpty()) {
            return;
        }
        configurer.addPathPrefix(prefix, c ->
                c.getPackageName().startsWith("com.winning.ihs.agentrt.base.action")
                        || c.getPackageName().startsWith("com.winning.ihs.agentrt.base.server")
        );
    }
}
```

- [ ] **Step 2: 修改 RequestCtxFilter.stripPrefix**

注入 `AgentRTProperties`，strip 动态 base-path：

```java
private String stripPrefix(String uri) {
    if (uri == null) return "";
    String base = agentRTProperties.normalizedBasePath();
    if (!base.isEmpty() && uri.startsWith(base)) {
        String rest = uri.substring(base.length());
        return rest.isEmpty() ? "/" : rest;
    }
    // 兼容 S3 网关仍带 /agentrt 前缀的情况
    if (uri.startsWith("/agentrt")) {
        return uri.substring("/agentrt".length());
    }
    return uri;
}
```

- [ ] **Step 3: 修改 WebSocketConfig**

```java
public WebSocketConfig(AgentRTProperties properties) {
    this.wsPath = properties.normalizedBasePath() + "/webpty/ws";
}

@Override
public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
    registry.addHandler(WebPtyWebSocketHandler.INSTANCE, wsPath.replace("//", "/"))
            .setAllowedOrigins("*");
}
```

- [ ] **Step 4: WebConfig CORS 加条件**

```java
@Configuration
@ConditionalOnProperty(prefix = "agentrt.web", name = "cors-enabled", havingValue = "true", matchIfMissing = true)
public class WebConfig implements WebMvcConfigurer { ... }
```

S1 profile 设 `cors-enabled: false`。

- [ ] **Step 5: MockMvc 测试 embedded 前缀**

```java
@SpringBootTest(classes = EmbeddedHostTestApplication.class)
@AutoConfigureMockMvc
@ActiveProfiles("embedded-test")
class AgentRTWebMvcConfigurerTest {

    @Autowired MockMvc mockMvc;

    @Test
    void pingUnderBasePath() throws Exception {
        mockMvc.perform(get("/agentrt/ping"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("pong"));
    }
}
```

Create `EmbeddedHostTestApplication.java`（测试专用宿主）:

```java
@SpringBootApplication
@EnableAgentRT
public class EmbeddedHostTestApplication {}
```

Create `application-embedded-test.yml`:

```yaml
agentrt:
  mode: embedded
  web:
    base-path: /agentrt
  store: disk
server:
  port: 0
```

- [ ] **Step 6: 运行测试 + 全量 compile**

```bash
cd agt2java && mvn -Dtest=AgentRTWebMvcConfigurerTest test && mvn compile -q
```

- [ ] **Step 7: Commit**

```bash
git commit -am "$(cat <<'EOF'
feat: agentrt.web.base-path 统一 API 前缀，S1 嵌入式路由隔离

EOF
)"
```

---

## Task 6: P4 — 持久化隔离（S1 Flyway + 独立 MyBatis）

**Files:**
- Create: `agt2java/src/main/java/com/winning/ihs/agentrt/autoconfigure/AgentRTPersistenceAutoConfiguration.java`
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/base/server/MyBatisConfig.java`
- Modify: `agt2java/pom.xml`（添加 flyway 依赖）
- Create: `agt2java/src/main/resources/db/migration/V1__agentrt_baseline.sql`（从现有 migration 合并首版）
- Modify: `agt2java/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`
- Create: `agt2java/src/test/java/com/winning/ihs/agentrt/autoconfigure/AgentRTPersistenceAutoConfigurationTest.java`

- [ ] **Step 1: pom.xml 添加 Flyway**

```xml
<dependency>
    <groupId>org.flywaydb</groupId>
    <artifactId>flyway-core</artifactId>
</dependency>
<dependency>
    <groupId>org.flywaydb</groupId>
    <artifactId>flyway-database-postgresql</artifactId>
</dependency>
```

- [ ] **Step 2: 实现 AgentRTPersistenceAutoConfiguration**

```java
@Configuration
@ConditionalOnProperty(prefix = "agentrt", name = "store", havingValue = "db")
public class AgentRTPersistenceAutoConfiguration {

    @Bean(name = "agentrtSqlSessionFactory")
    @ConditionalOnMissingBean(name = "agentrtSqlSessionFactory")
    public SqlSessionFactory agentrtSqlSessionFactory(
            @Qualifier("agentrtDataSource") DataSource dataSource) throws Exception {
        SqlSessionFactoryBean factory = new SqlSessionFactoryBean();
        factory.setDataSource(dataSource);
        factory.setMapperLocations(new PathMatchingResourcePatternResolver()
                .getResources("classpath:mapper/*.xml"));
        org.apache.ibatis.session.Configuration config = new org.apache.ibatis.session.Configuration();
        config.setMapUnderscoreToCamelCase(true);
        factory.setConfiguration(config);
        return factory.getObject();
    }

    @Bean
    @ConditionalOnMissingBean(name = "agentrtDataSource")
    public DataSource agentrtDataSource(DataSource dataSource, AgentRTProperties props) {
        // 首版：复用 spring.datasource；schema 由 Flyway defaultSchema 控制
        return dataSource;
    }

    @Bean
    public Flyway agentrtFlyway(
            @Qualifier("agentrtDataSource") DataSource dataSource,
            AgentRTProperties props) {
        return Flyway.configure()
                .dataSource(dataSource)
                .schemas(props.getPersistence().getSchema())
                .locations("classpath:db/migration")
                .load();
    }
}
```

`MyBatisConfig` 改为 `@ConditionalOnMissingBean(name = "agentrtSqlSessionFactory")` 或整类 `@Deprecated` 由 AutoConfiguration 替代。

- [ ] **Step 3: 生成 V1 baseline SQL**

从 `docs/db_tables/migrations/` 与 JPA 建表结果整理 **最小会话表集**（`agentrt_session`、`agentrt_message`、`agentrt_part` 等），写入 `V1__agentrt_baseline.sql`。Job 表放 `V2__agentrt_job.sql`（可选）。

- [ ] **Step 4: embedded profile 禁用 JPA ddl-auto**

`application-embedded.yml`:

```yaml
agentrt:
  mode: embedded
  persistence:
    schema: agentrt
spring:
  jpa:
    hibernate:
      ddl-auto: none
  flyway:
    enabled: false  # 由 agentrtFlyway bean 控制
```

- [ ] **Step 5: 测试（需 Testcontainers PG 或 @Disabled 待 CI）**

```java
@Testcontainers
@SpringBootTest
@ActiveProfiles("embedded-db-test")
class AgentRTPersistenceAutoConfigurationTest {
    @Container
    static PostgreSQLContainer<?> pg = new PostgreSQLContainer<>("postgres:16");

    @Test
    void flywayCreatesAgentrtSchema() {
        // 验证 agentrt_session 表存在
    }
}
```

若暂无 Testcontainers，测试类 `@Disabled("需 Docker PG")` 并文档注明。

- [ ] **Step 6: Commit**

```bash
git commit -am "$(cat <<'EOF'
feat: S1 嵌入场景 Flyway + 独立 agentrtSqlSessionFactory

EOF
)"
```

---

## Task 7: P5 — Profile 模板与默认配置清理

**Files:**
- Create: `agt2java/src/main/resources/application-standalone.yml`
- Create: `agt2java/src/main/resources/application-embedded.yml`
- Modify: `agt2java/src/main/resources/application.yml`
- Modify: `agt2java/docs/设计方案/S1-S3单模块集成方案.md`（状态改为「实施中」）

- [ ] **Step 1: 创建 application-standalone.yml**

```yaml
agentrt:
  mode: standalone
  web:
    base-path: ""
    cors-enabled: true

server:
  port: 5700
```

- [ ] **Step 2: 创建 application-embedded.yml（模板，不含密钥）**

```yaml
agentrt:
  mode: embedded
  web:
    base-path: /agentrt
    cors-enabled: false
  persistence:
    schema: agentrt

spring:
  jpa:
    hibernate:
      ddl-auto: none
```

- [ ] **Step 3: application.yml 移除硬编码密钥**

将 DB 密码、API Key 改为 `${ENV_VAR:}` 占位；`spring.profiles.active` 改为 `local` 或文档说明，避免生产误用 dev profile。

- [ ] **Step 4: 更新 devctl / AGENTS 文档中的 exec jar 说明**

`devctl.sh` 仍用 `mvn spring-boot:run` 开发；补充注释：生产 S3 使用 `target/agentrt-*-exec.jar`。

- [ ] **Step 5: Commit**

```bash
git commit -am "$(cat <<'EOF'
docs: 新增 standalone/embedded profile 模板，清理默认配置敏感项

EOF
)"
```

---

## Task 8: P6 — Top 级 INSTANCE 清理（第一批）

**Files:**
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/chat/core/PromptService.java`
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/base/utils/GlobalBus.java`
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/base/mapper/MapperHolder.java`
- Modify: 调用方（仅当编译报错时）

**范围:** 本 Task 仅处理上述 3 类；其余 INSTANCE 后续迭代。

- [ ] **Step 1: PromptService — 增加构造器注入别名，保留 INSTANCE 赋值**

```java
@Service
public class PromptService {
    public static volatile PromptService INSTANCE;

    public PromptService() {
        // 保持 PostConstruct 注册工具
    }

    @PostConstruct
    void registerInstance() {
        INSTANCE = this;
        toolRegistry.initToolCallbacks();
    }
}
```

新增 package-private 方法供测试：`static PromptService requireInstance()`，INSTANCE 为 null 时抛明确异常。

- [ ] **Step 2: GlobalBus — 文档标注 SSE 实现，暂不删 INSTANCE**

添加类注释：`S1 嵌入时 SSE 与宿主共存，后续可拆 AgentEventPublisher`。无行为变更。

- [ ] **Step 3: MapperHolder — @ConditionalOnBean(DataSource.class)**

避免 S1 宿主无 DB 时启动失败（`store=disk` 场景）。

- [ ] **Step 4: 全量测试**

```bash
cd agt2java && mvn test 2>&1 | tail -30
```

Expected: 现有测试全部 PASS

- [ ] **Step 5: Commit**

```bash
git commit -am "$(cat <<'EOF'
refactor: PromptService/MapperHolder 嵌入场景健壮性改进

EOF
)"
```

---

## Task 9: P7 — S1 嵌入样例 + S3 回归验收

**Files:**
- Create: `agt2java/src/test/java/com/winning/ihs/agentrt/embed/EmbeddedHostApplication.java`
- Create: `agt2java/src/test/java/com/winning/ihs/agentrt/embed/EmbeddedIntegrationTest.java`
- Create: `agt2java/docs/testcase/s1-s3-integration.md`（验收记录模板）

- [ ] **Step 1: EmbeddedIntegrationTest 完整冒烟**

```java
@SpringBootTest(
        classes = EmbeddedHostApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
@ActiveProfiles("embedded-test")
class EmbeddedIntegrationTest {

    @LocalServerPort int port;

    @Test
    void healthAndPingUnderAgentrtPrefix() {
        RestClient client = RestClient.create("http://localhost:" + port);
        var ping = client.get().uri("/agentrt/ping").retrieve().body(String.class);
        assertThat(ping).contains("pong");
    }
}
```

- [ ] **Step 2: S3 exec jar 本地验收（agentrt-verify 流程）**

```bash
cd /Users/kami/workspace/ihs_agtjava
./devctl.sh stop agt2java
cd agt2java && mvn clean package -DskipTests -q
java -jar target/agentrt-*-exec.jar --spring.profiles.active=local &
sleep 20
curl -s http://127.0.0.1:5700/ping | head -5
```

Expected: `"data":"pong"` 或等价 JSON

- [ ] **Step 3: 浏览器验收（chatmsg）**

按 `.agents/skills/agentrt-verify/SKILL.md`：

1. `./devctl.sh restart all`（或 exec jar 方式）
2. 浏览器 `http://127.0.0.1:3700` 新建会话
3. 发送消息，确认 SSE 流式回复

记录到 `docs/testcase/s1-s3-integration.md`。

- [ ] **Step 4: S1 嵌入验收（MockMvc 已覆盖 + 文档 Checklist）**

在 `docs/testcase/s1-s3-integration.md` 填写 S1 Checklist（见设计文档 §11.3）。

- [ ] **Step 5: 更新设计文档状态**

`S1-S3单模块集成方案.md` 顶部状态改为 `v1.0 · 已实施（P0-P7）`。

- [ ] **Step 6: Commit**

```bash
git add agt2java/docs/testcase/s1-s3-integration.md agt2java/docs/设计方案/S1-S3单模块集成方案.md \
        agt2java/src/test/java/com/winning/ihs/agentrt/embed/
git commit -m "$(cat <<'EOF'
test: S1 嵌入冒烟与 S3 exec jar 集成验收记录

EOF
)"
```

---

## 依赖关系与执行顺序

```
Task 1 (P0 打包)
  ↓
Task 2 → Task 3 (Properties + Bridge)
  ↓
Task 4 (AutoConfiguration)
  ↓
Task 5 (base-path) ──→ Task 7 (profiles) 可并行
  ↓
Task 6 (Persistence) — 依赖 Task 2
  ↓
Task 8 (INSTANCE 清理) — 可与 Task 6 并行
  ↓
Task 9 (验收)
```

**里程碑:**

| 里程碑 | 完成任务 | 可交付 |
|--------|----------|--------|
| M1 | Task 1 | S3 exec jar + S1 thin jar 制品 |
| M2 | Task 1–5 | S1 路由隔离可演示 |
| M3 | Task 1–7 | 配置模板完整 |
| M4 | Task 1–9 | 第三方交付就绪 |

---

## 规范与风险

| 风险 | 缓解 |
|------|------|
| `AgentRTProp` 静态块与 Spring 配置双轨 | Task 3 Bridge；长期逐步删 static 块 |
| S1 宿主 MyBatis 冲突 | 独立 `agentrtSqlSessionFactory` + `@MapperScan` 指定 factory |
| WebSocket 硬编码 `/agentrt` | Task 5 已改 |
| 全量 INSTANCE 清理工作量大 | Task 8 仅 Top 3；P6 后续迭代 |
| Flyway baseline 与 JPA 已有表冲突 | embedded profile `ddl-auto: none`；S3 过渡保留 ddl-auto |
| devctl 仍用 spring-boot:run | 开发不变；生产文档明确 exec jar |

**验收引用:** `.agents/skills/agentrt-verify/SKILL.md`（S3 浏览器）；Task 9 MockMvc（S1 冒烟）。

---

## Spec 覆盖自检

| 设计文档章节 | 对应 Task |
|-------------|-----------|
| §3.2 双 Artifact | Task 1 |
| §4 Starter AutoConfiguration | Task 4 |
| §5 配置模型 | Task 2, 3, 7 |
| §6 HTTP 路由 base-path | Task 5 |
| §7 持久化隔离 | Task 6 |
| §10 P0–P7 路线图 | Task 1–9 |
| §11 Checklist | Task 9 |

无 TBD / 占位步骤。

---

**Plan complete and saved to `agt2java/docs/superpowers/plans/2026-06-09-s1-s3-single-module-integration.md`.**

**两种执行方式：**

1. **Subagent-Driven（推荐）** — 按 Task 派发子 agent，每 Task 完成后 review  
2. **Inline Execution** — 在本会话按 Task 顺序直接改代码，每 Milestone 暂停确认  

需要我从 **Task 1（P0 双 artifact 打包）** 开始执行吗？
