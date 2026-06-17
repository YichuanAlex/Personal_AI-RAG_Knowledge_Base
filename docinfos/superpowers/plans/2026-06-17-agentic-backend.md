# Agentic Backend 框架搭建 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在 backend/ 下创建 Spring Boot 项目 agentic，嵌入式集成 agt2java runtime，SQLite 存储管理数据，demo 能通

**Architecture:** 聚合 POM 管理 agt2java + agentic 两个模块；agentic Maven 依赖 agt2java jar，用 @EnableAgentRT 嵌入 runtime（同进程）；agt2java Controller 通过 AgentRTWebMvcConfigurer 的 pathPrefix 机制自动获得 /agentrt 前缀，agentic Controller 使用 /agentic 前缀；双数据源 — SQLite（Spring 默认 DS）给 agentic 管理数据，PG（agentrt.datasource.* 独立 DS）给 agt2java 对话数据

**Tech Stack:** Spring Boot 3.4.5, Java 17, Maven, SQLite (sqlite-jdbc + hibernate-community-dialects), MyBatis 3.0.4, JPA, agt2java agentrt 0.1.9-SNAPSHOT

---

## File Structure

### 新增文件

| 文件 | 职责 |
|---|---|
| `pom.xml` (根目录) | 聚合 POM，modules: agt2java, backend |
| `backend/pom.xml` | agentic 项目 POM，依赖 agt2java + SQLite |
| `backend/src/main/java/com/winning/ihs/agentic/AgenticApplication.java` | 启动类，@EnableAgentRT 嵌入 runtime |
| `backend/src/main/java/com/winning/ihs/agentic/config/SQLiteConfig.java` | SQLite DataSource + JPA + MyBatis 配置 |
| `backend/src/main/java/com/winning/ihs/agentic/config/WebConfig.java` | CORS 配置 |
| `backend/src/main/java/com/winning/ihs/agentic/model/DemoItem.java` | Demo JPA 实体 |
| `backend/src/main/java/com/winning/ihs/agentic/mapper/DemoItemMapper.java` | Demo MyBatis Mapper |
| `backend/src/main/java/com/winning/ihs/agentic/service/DemoItemService.java` | Demo Service |
| `backend/src/main/java/com/winning/ihs/agentic/controller/AgenticHealthController.java` | 健康检查 API |
| `backend/src/main/java/com/winning/ihs/agentic/controller/AgenticDemoController.java` | Demo CRUD API |
| `backend/src/main/resources/application.properties` | 主配置 |
| `backend/src/main/resources/application-dev.properties` | 开发环境配置 |
| `backend/src/test/java/com/winning/ihs/agentic/AgenticApplicationTest.java` | 启动测试 |

### 修改文件

| 文件 | 修改内容 |
|---|---|
| 无 | agt2java 项目不做任何修改 |

---

### Task 1: 根目录聚合 POM

**Files:**
- Create: `pom.xml` (根目录 ihs_agtjava/)

- [ ] **Step 1: 创建根目录 pom.xml**

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <groupId>com.winning.ihs</groupId>
    <artifactId>ihs-agtjava</artifactId>
    <version>0.1.0-SNAPSHOT</version>
    <packaging>pom</packaging>
    <name>ihs-agtjava</name>
    <description>聚合 POM — 管理 agt2java (agentrt runtime) + backend (agentic 管理控制台)</description>

    <modules>
        <module>agt2java</module>
        <module>backend</module>
    </modules>
</project>
```

- [ ] **Step 2: 验证聚合 POM 能识别模块**

Run: `cd /Users/kami/workspace/ihs_agtjava && mvn help:effective-pom -pl backend -N`
Expected: 报错 "Cannot find module backend"（因为 backend pom.xml 还不存在），说明聚合 POM 本身结构正确

- [ ] **Step 3: Commit**

```bash
git add pom.xml
git commit -m "feat: 添加根目录聚合 POM 管理 agt2java + backend 模块"
```

---

### Task 2: backend 项目 POM

**Files:**
- Create: `backend/pom.xml`

- [ ] **Step 1: 创建 backend pom.xml**

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>3.4.5</version>
        <relativePath/>
    </parent>

    <groupId>com.winning.ihs</groupId>
    <artifactId>agentic</artifactId>
    <version>0.1.0-SNAPSHOT</version>
    <name>agentic</name>
    <description>Agent 管理控制台 — 嵌入式集成 agt2java runtime，SQLite 持久化管理数据</description>

    <properties>
        <java.version>17</java.version>
        <spring-ai.version>1.1.6</spring-ai.version>
        <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
    </properties>

    <dependencyManagement>
        <dependencies>
            <dependency>
                <groupId>org.springframework.ai</groupId>
                <artifactId>spring-ai-bom</artifactId>
                <version>${spring-ai.version}</version>
                <type>pom</type>
                <scope>import</scope>
            </dependency>
        </dependencies>
    </dependencyManagement>

    <dependencies>
        <!-- agt2java agentrt runtime（嵌入式） -->
        <dependency>
            <groupId>com.winning.ihs</groupId>
            <artifactId>agentrt</artifactId>
            <version>0.1.9-SNAPSHOT</version>
        </dependency>

        <!-- Spring Boot Web -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>

        <!-- JPA / Hibernate（SQLite 管理数据建表） -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-data-jpa</artifactId>
        </dependency>

        <!-- Hibernate Community Dialects（SQLite dialect 支持） -->
        <dependency>
            <groupId>org.hibernate.orm</groupId>
            <artifactId>hibernate-community-dialects</artifactId>
        </dependency>

        <!-- MyBatis -->
        <dependency>
            <groupId>org.mybatis.spring.boot</groupId>
            <artifactId>mybatis-spring-boot-starter</artifactId>
            <version>3.0.4</version>
        </dependency>

        <!-- SQLite JDBC -->
        <dependency>
            <groupId>org.xerial</groupId>
            <artifactId>sqlite-jdbc</artifactId>
            <version>3.45.1.0</version>
        </dependency>

        <!-- Lombok -->
        <dependency>
            <groupId>org.projectlombok</groupId>
            <artifactId>lombok</artifactId>
            <optional>true</optional>
        </dependency>

        <!-- OpenAPI / Swagger -->
        <dependency>
            <groupId>org.springdoc</groupId>
            <artifactId>springdoc-openapi-starter-webmvc-ui</artifactId>
            <version>2.8.8</version>
        </dependency>

        <!-- Test -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
    </dependencies>

    <build>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
                <configuration>
                    <classifier>exec</classifier>
                    <attach>false</attach>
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
            </plugin>
            <plugin>
                <groupId>org.apache.maven.plugins</groupId>
                <artifactId>maven-compiler-plugin</artifactId>
                <configuration>
                    <annotationProcessorPaths>
                        <path>
                            <groupId>org.projectlombok</groupId>
                            <artifactId>lombok</artifactId>
                            <version>${lombok.version}</version>
                        </path>
                    </annotationProcessorPaths>
                </configuration>
            </plugin>
            <plugin>
                <groupId>org.apache.maven.plugins</groupId>
                <artifactId>maven-surefire-plugin</artifactId>
                <configuration>
                    <reuseForks>true</reuseForks>
                    <useManifestOnlyJar>true</useManifestOnlyJar>
                </configuration>
            </plugin>
        </plugins>
    </build>

    <profiles>
        <profile>
            <id>dev</id>
            <activation>
                <activeByDefault>true</activeByDefault>
            </activation>
            <build>
                <resources>
                    <resource>
                        <directory>src/main/resources</directory>
                    </resource>
                </resources>
            </build>
        </profile>
    </profiles>
</project>
```

- [ ] **Step 2: 验证 Maven 能解析 agt2java 依赖**

Run: `cd /Users/kami/workspace/ihs_agtjava && mvn dependency:resolve -pl backend -am`
Expected: 成功解析 agentrt 0.1.9-SNAPSHOT 及所有传递依赖（reactor 会先编译 agt2java）

- [ ] **Step 3: Commit**

```bash
git add backend/pom.xml
git commit -m "feat: 创建 agentic 项目 POM，依赖 agt2java runtime + SQLite"
```

---

### Task 3: 启动类 + 配置文件

**Files:**
- Create: `backend/src/main/java/com/winning/ihs/agentic/AgenticApplication.java`
- Create: `backend/src/main/resources/application.properties`
- Create: `backend/src/main/resources/application-dev.properties`

- [ ] **Step 1: 创建 AgenticApplication.java**

```java
package com.winning.ihs.agentic;

import com.winning.ihs.agentrt.auto.configure.EnableAgentRT;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Agentic 管理控制台启动类 — 嵌入式集成 agt2java runtime。
 * @EnableAgentRT 触发 AgentRTAutoConfiguration，自动注册 agentrt 的全部 Bean 和 Controller。
 */
@SpringBootApplication
@EnableAgentRT
public class AgenticApplication {
    public static void main(String[] args) {
        SpringApplication.run(AgenticApplication.class, args);
    }
}
```

- [ ] **Step 2: 创建 application.properties**

```properties
# --- agentic 基础配置 ---
server.port=5800
spring.profiles.active=dev

# --- SQLite 数据源（agentic 管理数据） ---
spring.datasource.url=jdbc:sqlite:.run/agentic.db
spring.datasource.driver-class-name=org.sqlite.JDBC
spring.jpa.database-platform=org.hibernate.community.dialect.SQLiteDialect
spring.jpa.hibernate.ddl-auto=update
spring.jpa.show-sql=false

# --- agentrt runtime 嵌入式配置 ---
agentrt.enabled=true
agentrt.mode=embedded
agentrt.web.base-path=/agentrt
agentrt.root-dir=.run

# --- agentrt 数据源（PostgreSQL，对话数据） ---
agentrt.datasource.url=jdbc:postgresql://localhost:5434/agentrt
agentrt.datasource.driver-class-name=org.postgresql.Driver
agentrt.datasource.username=agentrt
agentrt.datasource.password=agentrt
agentrt.jpa.hibernate.ddl-auto=update
```

- [ ] **Step 3: 创建 application-dev.properties**

```properties
# 开发环境配置 — SQLite 路径使用 .run 目录
spring.datasource.url=jdbc:sqlite:.run/agentic.db

# agentrt 数据源 — 开发环境 PG 配置
agentrt.datasource.url=jdbc:postgresql://localhost:5434/agentrt
agentrt.datasource.username=agentrt
agentrt.datasource.password=agentrt

# LLM provider（开发环境用环境变量）
agentrt.provider.dashscope.base-url=https://dashscope.aliyuncs.com/compatible-mode/v1
agentrt.provider.dashscope.api-key=${DASHSCOPE_API_KEY:sk-placeholder}
agentrt.model=dashscope:qwen-plus
agentrt.default-agent=general
```

- [ ] **Step 4: Commit**

```bash
git add backend/src/
git commit -m "feat: 创建 AgenticApplication 启动类 + 配置文件"
```

---

### Task 4: SQLite DataSource 配置

双数据源需要显式配置 SQLite DataSource 为 Spring 默认，并排除 MyBatis 自动配置与 agentrt 的 DataSource 冲突。agt2java 的 DataSource 由 `AgentRTAutoConfiguration` 通过 `agentrt.datasource.*` 独立创建，不占用 `spring.datasource.*`。

**Files:**
- Create: `backend/src/main/java/com/winning/ihs/agentic/config/SQLiteConfig.java`
- Modify: `backend/src/main/java/com/winning/ihs/agentic/AgenticApplication.java` (添加 exclude)

- [ ] **Step 1: 修改 AgenticApplication.java 排除 MyBatis 自动配置**

因为 MyBatis 自动配置会绑定 `spring.datasource`，而我们需要让 agt2java 的 MyBatis 用 `agentrt.datasource`。先排除它，在 SQLiteConfig 中手动配置。

```java
package com.winning.ihs.agentic;

import com.winning.ihs.agentrt.auto.configure.EnableAgentRT;
import org.mybatis.spring.boot.MybatisAutoConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Agentic 管理控制台启动类 — 嵌入式集成 agt2java runtime。
 * 排除 MybatisAutoConfiguration 以避免与 agentrt 独立 DataSource 冲突，
 * 在 SQLiteConfig 中为 agentic 管理数据手动配置 MyBatis。
 */
@SpringBootApplication(exclude = {MybatisAutoConfiguration.class})
@EnableAgentRT
public class AgenticApplication {
    public static void main(String[] args) {
        SpringApplication.run(AgenticApplication.class, args);
    }
}
```

- [ ] **Step 2: 创建 SQLiteConfig.java**

注意：因为排除了 MybatisAutoConfiguration，agentrt 的 MyBatis 由其自己的配置处理（通过 `AgentRTMybatisAutoConfiguration` 或类似机制绑定 `agentrt.datasource`）。agentic 的 MyBatis 需要手动配置绑定 SQLite DataSource。

```java
package com.winning.ihs.agentic.config;

import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;

/**
 * SQLite DataSource + MyBatis 配置 — 为 agentic 管理数据提供独立的 SqlSessionFactory。
 * 只扫描 com.winning.ihs.agentic.mapper 包下的 Mapper，
 * agentrt 的 Mapper 由其自己的 MyBatis 配置处理。
 */
@Configuration
@MapperScan(basePackages = "com.winning.ihs.agentic.mapper", sqlSessionFactoryRef = "agenticSqlSessionFactory")
public class SQLiteConfig {

    @Bean
    public DataSource agenticDataSource() {
        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setDriverClassName("org.sqlite.JDBC");
        ds.setUrl("jdbc:sqlite:.run/agentic.db");
        return ds;
    }

    @Bean
    public SqlSessionFactory agenticSqlSessionFactory(DataSource agenticDataSource) throws Exception {
        SqlSessionFactoryBean factory = new SqlSessionFactoryBean();
        factory.setDataSource(agenticDataSource);
        // SQLite 不需要事务管理器特殊配置
        return factory.getObject();
    }
}
```

- [ ] **Step 3: Commit**

```bash
git add backend/src/main/java/com/winning/ihs/agentic/AgenticApplication.java backend/src/main/java/com/winning/ihs/agentic/config/SQLiteConfig.java
git commit -m "feat: 配置 SQLite DataSource + MyBatis，排除默认 MybatisAutoConfiguration"
```

---

### Task 5: CORS + Web 配置

**Files:**
- Create: `backend/src/main/java/com/winning/ihs/agentic/config/WebConfig.java`

- [ ] **Step 1: 创建 WebConfig.java**

agt2java 已有自己的 CORS 配置（`agentrt.web.cors-enabled=true`），agentic 需要确保 `/agentic/**` 路径也允许跨域（供 frontend 调用）。

```java
package com.winning.ihs.agentic.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * CORS 配置 — 允许 frontend 开发服务器跨域访问 agentic API。
 * agentrt 的 CORS 由其自己的配置处理，此配置只针对 /agentic 路径。
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/agentic/**")
                .allowedOrigins("http://localhost:5173", "http://localhost:3700")
                .allowedMethods("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(true);
    }
}
```

- [ ] **Step 2: Commit**

```bash
git add backend/src/main/java/com/winning/ihs/agentic/config/WebConfig.java
git commit -m "feat: 添加 CORS 配置允许 frontend 跨域访问 agentic API"
```

---

### Task 6: Demo 实体 + Mapper + Service

**Files:**
- Create: `backend/src/main/java/com/winning/ihs/agentic/model/DemoItem.java`
- Create: `backend/src/main/java/com/winning/ihs/agentic/mapper/DemoItemMapper.java`
- Create: `backend/src/main/java/com/winning/ihs/agentic/service/DemoItemService.java`

- [ ] **Step 1: 创建 DemoItem.java**

使用 agt2java 的 `Result<T>` 作为响应封装（已通过 agentrt 依赖引入）。实体使用 Lombok + JPA。

```java
package com.winning.ihs.agentic.model;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Demo 实体 — 验证 SQLite + JPA + MyBatis 集成。
 */
@Data
@NoArgsConstructor
@Entity
@Table(name = "demo_item")
public class DemoItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    private String description;
    private LocalDateTime createdAt;
}
```

- [ ] **Step 2: 创建 DemoItemMapper.java**

```java
package com.winning.ihs.agentic.mapper;

import com.winning.ihs.agentic.model.DemoItem;
import org.apache.ibatis.annotations.*;

import java.util.List;

/**
 * DemoItem MyBatis Mapper — SQLite 数据访问。
 */
@Mapper
public interface DemoItemMapper {

    @Select("SELECT * FROM demo_item")
    List<DemoItem> findAll();

    @Select("SELECT * FROM demo_item WHERE id = #{id}")
    DemoItem findById(Long id);

    @Insert("INSERT INTO demo_item(name, description, created_at) VALUES(#{name}, #{description}, #{createdAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(DemoItem item);

    @Update("UPDATE demo_item SET name=#{name}, description=#{description} WHERE id=#{id}")
    int update(DemoItem item);

    @Delete("DELETE FROM demo_item WHERE id = #{id}")
    int deleteById(Long id);
}
```

- [ ] **Step 3: 创建 DemoItemService.java**

```java
package com.winning.ihs.agentic.service;

import com.winning.ihs.agentic.mapper.DemoItemMapper;
import com.winning.ihs.agentic.model.DemoItem;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Demo 服务层 — 管理 DemoItem CRUD。
 */
@Service
public class DemoItemService {

    private final DemoItemMapper mapper;

    public DemoItemService(DemoItemMapper mapper) {
        this.mapper = mapper;
    }

    public List<DemoItem> list() {
        return mapper.findAll();
    }

    public DemoItem get(Long id) {
        return mapper.findById(id);
    }

    public DemoItem create(String name, String description) {
        DemoItem item = new DemoItem();
        item.setName(name);
        item.setDescription(description);
        item.setCreatedAt(LocalDateTime.now());
        mapper.insert(item);
        return item;
    }

    public DemoItem update(Long id, String name, String description) {
        DemoItem item = mapper.findById(id);
        if (item == null) { return null; }
        item.setName(name);
        item.setDescription(description);
        mapper.update(item);
        return item;
    }

    public boolean delete(Long id) {
        return mapper.deleteById(id) > 0;
    }
}
```

- [ ] **Step 4: Commit**

```bash
git add backend/src/main/java/com/winning/ihs/agentic/model/ backend/src/main/java/com/winning/ihs/agentic/mapper/ backend/src/main/java/com/winning/ihs/agentic/service/
git commit -m "feat: 添加 DemoItem 实体、Mapper、Service 验证 SQLite 集成"
```

---

### Task 7: Controller 层

**Files:**
- Create: `backend/src/main/java/com/winning/ihs/agentic/controller/AgenticHealthController.java`
- Create: `backend/src/main/java/com/winning/ihs/agentic/controller/AgenticDemoController.java`

- [ ] **Step 1: 创建 AgenticHealthController.java**

复用 agt2java 的 `Result<T>` 封装类（通过 Maven 传递依赖已可引用）。健康检查返回 agentic 自身状态 + agentrt runtime 状态。

```java
package com.winning.ihs.agentic.controller;

import com.winning.ihs.agentrt.base.model.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.lang.management.ManagementFactory;
import java.util.Map;

/**
 * 健康检查 — 返回 agentic + agentrt runtime 状态。
 */
@RestController
@RequestMapping("/agentic/health")
public class AgenticHealthController {

    @GetMapping
    public Result<Map<String, Object>> health() {
        long uptimeMs = ManagementFactory.getRuntimeMXBean().getUptime();
        Map<String, Object> info = Map.of(
                "status", "UP",
                "service", "agentic",
                "uptime", uptimeMs
        );
        return Result.success(info);
    }
}
```

- [ ] **Step 2: 创建 AgenticDemoController.java**

```java
package com.winning.ihs.agentic.controller;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentic.model.DemoItem;
import com.winning.ihs.agentic.service.DemoItemService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Demo CRUD API — 验证 SQLite + REST 集成。
 */
@RestController
@RequestMapping("/agentic/demo")
public class AgenticDemoController {

    private final DemoItemService service;

    public AgenticDemoController(DemoItemService service) {
        this.service = service;
    }

    @GetMapping
    public Result<List<DemoItem>> list() {
        return Result.success(service.list());
    }

    @GetMapping("/{id}")
    public Result<DemoItem> get(@PathVariable Long id) {
        DemoItem item = service.get(id);
        if (item == null) { return Result.error(404, "DemoItem not found"); }
        return Result.success(item);
    }

    @PostMapping
    public Result<DemoItem> create(@RequestBody CreateRequest req) {
        return Result.success(service.create(req.name, req.description));
    }

    @PutMapping("/{id}")
    public Result<DemoItem> update(@PathVariable Long id, @RequestBody UpdateRequest req) {
        DemoItem item = service.update(id, req.name, req.description);
        if (item == null) { return Result.error(404, "DemoItem not found"); }
        return Result.success(item);
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        if (!service.delete(id)) { return Result.error(404, "DemoItem not found"); }
        return Result.success();
    }

    public record CreateRequest(String name, String description) {}
    public record UpdateRequest(String name, String description) {}
}
```

- [ ] **Step 3: Commit**

```bash
git add backend/src/main/java/com/winning/ihs/agentic/controller/
git commit -m "feat: 添加健康检查和 Demo CRUD Controller"
```

---

### Task 8: 启动测试

**Files:**
- Create: `backend/src/test/java/com/winning/ihs/agentic/AgenticApplicationTest.java`

- [ ] **Step 1: 创建 AgenticApplicationTest.java**

```java
package com.winning.ihs.agentic;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 启动测试 — 验证 AgenticApplication + @EnableAgentRT 能成功启动。
 */
@SpringBootTest
class AgenticApplicationTest {

    @Test
    void contextLoads() {
        // 如果 Spring 上下文能成功加载，说明嵌入式 agentrt runtime 集成成功
    }
}
```

- [ ] **Step 2: Commit**

```bash
git add backend/src/test/
git commit -m "feat: 添加 AgenticApplication 启动测试"
```

---

### Task 9: 编译验证 + 启动验证

- [ ] **Step 1: 从根目录编译整个项目**

Run: `cd /Users/kami/workspace/ihs_agtjava && mvn compile -am`
Expected: agt2java 先编译成功，然后 backend 编译成功，无错误

- [ ] **Step 2: 检查启动（仅验证日志输出，不需要 PG）**

如果本地没有 PostgreSQL，启动会因 agentrt datasource 连接失败而报错。这是预期行为 — 验证编译和 Bean 注册是否正确。查看日志中是否有 `AgentRTAutoConfiguration` 相关的 Bean 注册日志。

Run: `cd /Users/kami/workspace/ihs_agtjava/backend && mvn spring-boot:run -Dspring-boot.run.profiles=dev`
Expected: 启动日志中能看到 agentrt runtime 初始化信息。如果 PG 不可用会报 datasource 连接错误，但 Bean 注册部分应该正常。

- [ ] **Step 3: 如果 PG 不可用，创建一个不需要 PG 的 minimal 配置进行验证**

创建 `backend/src/main/resources/application-nopg.properties`：

```properties
# 临时测试配置 — 不连接 PG，只验证 agentic 部分
agentrt.enabled=false
spring.datasource.url=jdbc:sqlite:.run/agentic-test.db
```

Run: `cd /Users/kami/workspace/ihs_agtjava/backend && mvn spring-boot:run -Dspring-boot.run.profiles=nopg`
Expected: agentic 启动成功，SQLite 数据库文件生成，`GET /agentic/health` 返回 `{"status":"UP","service":"agentic","uptime":...}`

- [ ] **Step 4: 验证 Demo CRUD**

Run: `curl -s http://localhost:5800/agentic/health`
Expected: 返回健康状态 JSON

Run: `curl -s -X POST http://localhost:5800/agentic/demo -H 'Content-Type: application/json' -d '{"name":"test","description":"hello"}'`
Expected: 返回创建的 DemoItem

Run: `curl -s http://localhost:5800/agentic/demo`
Expected: 返回列表包含刚创建的 item

Run: `curl -s http://localhost:5800/agentic/demo/1`
Expected: 返回 id=1 的 item

- [ ] **Step 5: 测试完毕清理端口**

Run: `kill $(lsof -ti:5800) 2>/dev/null; echo "端口 5800 已清理"`

- [ ] **Step 6: Commit（如果有临时 nopg 配置）**

```bash
git add backend/src/main/resources/application-nopg.properties
git commit -m "feat: 添加 nopg 测试配置（不需要 PG 即可验证 agentic 框架）"
```

---

### Task 10: 整体验收 + 清理

- [ ] **Step 1: 全项目编译验证**

Run: `cd /Users/kami/workspace/ihs_agtjava && mvn compile`
Expected: 两个模块都编译成功

- [ ] **Step 2: 确认验收标准**

逐条确认设计文档的验收标准：
1. ✅ `mvn compile` 在根目录能同时编译 agt2java + agentic
2. ✅ `AgenticApplication` 能启动（nopg 模式），日志显示 Bean 注册
3. ✅ `GET /agentic/health` 返回健康状态
4. ✅ Demo CRUD 操作数据存入 SQLite 文件
5. 待 PG 环境就绪后验证：`GET /agentrt/health` 返回 agentrt 健康状态
6. 待 PG 环境就绪后验证：frontend 代理到 5800 后能正常对话

- [ ] **Step 3: 确认端口清理**

Run: `lsof -ti:5800 2>/dev/null && kill $(lsof -ti:5800) || echo "端口 5800 无进程"`
Expected: 端口已清理或无进程占用

---

## Self-Review

### Spec Coverage Check

| Spec 要求 | Plan Task |
|---|---|
| 聚合 POM | Task 1 |
| backend POM (Spring Boot 3.4.5 + agt2java + SQLite) | Task 2 |
| AgenticApplication + @EnableAgentRT | Task 3 |
| SQLite DataSource 配置 | Task 4 |
| CORS + Web 配置 | Task 5 |
| DemoItem 实体 | Task 6 |
| DemoItem Mapper | Task 6 |
| DemoItem Service | Task 6 |
| Health Controller | Task 7 |
| Demo CRUD Controller | Task 7 |
| application.properties | Task 3 |
| application-dev.properties | Task 3 |
| 双数据源隔离 | Task 4 |
| /agentic 前缀路由 | Task 7 (Controller @RequestMapping) |
| /agentrt 前缀路由 | agt2java AgentRTWebMvcConfigurer 自动处理 |
| 启动测试 | Task 8 |
| 编译验证 | Task 9 |
| Demo 验证 | Task 9 |
| 端口清理 | Task 9, Task 10 |

### Placeholder Scan

- 无 TBD / TODO / "implement later"
- 无 "add appropriate error handling" / "handle edge cases"
- 所有代码步骤包含完整代码
- 无 "similar to Task N" 引用

### Type Consistency

- `DemoItem` 实体字段在 Mapper/Service/Controller 中一致：id(Long), name(String), description(String), createdAt(LocalDateTime)
- `DemoItemMapper.findAll()` 返回 `List<DemoItem>` → Service.list() 返回 `List<DemoItem>` → Controller.list() 返回 `Result<List<DemoItem>>`
- Controller 使用 `CreateRequest` / `UpdateRequest` record 类型，与 Service 方法签名 (String name, String description) 一致
- `Result<T>` 使用 agt2java 的类（`com.winning.ihs.agentrt.base.model.Result`），通过 Maven 传递依赖可引用
