# Agentic Backend 框架搭建设计

**日期**: 2026-06-17
**目标**: 在 backend/ 下创建 Spring Boot 项目 agentic，嵌入式集成 agt2java runtime，只新增管理类 REST API，SQLite 存储管理数据，demo 能通

## 1. 项目定位

agentic 是 agt2java 的管理控制台后端，嵌入式同进程运行：
- **嵌入式**: Maven 依赖 agt2java jar，用 `@EnableAgentRT` 注解嵌入 runtime
- **只做管理 API**: 对话类 API (`/agentrt/**`) 由 agt2java 内置 Controller 处理，agentic 只新增管理类 Controller
- **SQLite 管理数据**: agentic 的管理数据用嵌入式 SQLite，agt2java runtime 对话数据走自己的 PostgreSQL（`agentrt.datasource.*` 配置体系）

## 2. Maven 结构

根目录 `ihs_agtjava/` 新增聚合 POM：

```
ihs_agtjava/
  pom.xml                    ← 聚合 POM（新增）
  agt2java/                  ← 已有项目（不变）
  backend/                   ← 新项目 agentic
```

聚合 POM 管理 `agt2java` + `backend` 两个模块，开发时一条 `mvn compile` 同时编译，Maven reactor 自动处理依赖顺序。

### 根 pom.xml

- `packaging: pom`
- `modules: agt2java, backend`
- 仅做聚合，不定义依赖或插件

### backend pom.xml

- `parent: spring-boot-starter-parent:3.4.5`
- `groupId: com.winning.ihs`, `artifactId: agentic`, `version: 0.1.0-SNAPSHOT`
- 依赖 `com.winning.ihs:agentrt:0.1.9-SNAPSHOT`（agt2java）
- 其他依赖: spring-boot-starter-web, spring-boot-starter-data-jpa, mybatis-spring-boot-starter, sqlite-jdbc, lombok, springdoc-openapi

## 3. 项目结构

```
backend/
  pom.xml
  src/main/java/com/winning/ihs/agentic/
    AgenticApplication.java             # @SpringBootApplication + @EnableAgentRT
    config/
      SQLiteConfig.java                 # SQLite DataSource 配置
      WebConfig.java                    # CORS + 路径前缀配置
    controller/
      AgenticDemoController.java        # Demo CRUD API
      AgenticHealthController.java      # 健康检查
    model/
      DemoItem.java                     # Demo 实体（验证 SQLite + JPA）
    service/
      DemoItemService.java              # Demo 服务层
    mapper/
      DemoItemMapper.java               # Demo MyBatis mapper
  src/main/resources/
    application.properties              # 主配置（端口 5800、SQLite 路径等）
    application-dev.properties          # 开发环境配置
    schema.sql                          # SQLite DDL 初始化
    data.sql                            # Demo 初始数据
  src/test/java/com/winning/ihs/agentic/
    AgenticApplicationTest.java         # 启动测试
```

## 4. 双数据源配置

### SQLite（agentic 管理数据）

绑定到 `spring.datasource.*`（Spring 默认 DataSource）：

```properties
spring.datasource.url=jdbc:sqlite:${agentrt.root-dir}/agentic.db
spring.datasource.driver-class-name=org.sqlite.JDBC
spring.jpa.database-platform=org.hibernate.community.dialect.SQLiteDialect
spring.jpa.hibernate.ddl-auto=update
spring.jpa.show-sql=true
```

注意：Hibernate 对 SQLite 支持需要 `hibernate-community-dialects` 依赖（从 6.x 开始）。

### PostgreSQL（agt2java runtime 对话数据）

绑定到 `agentrt.datasource.*`，agt2java 自行配置，agentic 不干预：

```properties
agentrt.datasource.url=jdbc:postgresql://localhost:5434/agentrt
agentrt.datasource.driver-class-name=org.postgresql.Driver
agentrt.datasource.username=agentrt
agentrt.datasource.password=agentrt
```

agt2java 的 `AgentRTAutoConfiguration` 会创建独立的 DataSource Bean（限定名 `agentrtDataSource`），与 Spring 默认 DataSource 不冲突。

## 5. 嵌入式集成

`AgenticApplication.java`:

```java
@SpringBootApplication
@EnableAgentRT  // 嵌入 agt2java runtime
public class AgenticApplication {
    public static void main(String[] args) {
        SpringApplication.run(AgenticApplication.class, args);
    }
}
```

`@EnableAgentRT` 会触发 `AgentRTAutoConfiguration`，自动扫描 `com.winning.ihs.agentrt` 下所有 Bean，注册 agt2java 的 27 个 Controller 和所有 Service/Mapper/Config。

## 6. REST API 路由

| 基础路径 | 处理方 | 用途 |
|---|---|---|
| `/agentic/**` | agentic Controller | 管理类 API（demo 阶段只有 health + demo CRUD） |
| `/agentrt/**` | agt2java 内置 Controller | 对话、Session、Agent、Job 等（路径前缀由 `agentrt.web.base-path` 控制） |

### agt2java 路径前缀

agt2java 通过 `AgentrtPrefixFilter` 给所有内置 Controller 加 `/agentrt` 前缀。嵌入式模式下保持此配置，确保 agt2java API 不与 agentic API 冲突。

### frontend 代理

开发时 frontend Vite 配置：
- `/agentrt` → `localhost:5800`（转发到 agt2java 内置 Controller）
- `/agentic` → `localhost:5800`（转发到 agentic Controller）

## 7. Demo 功能

Demo 阶段只验证框架能工作：

### DemoItem 实体

```java
@Entity
@Table(name = "demo_item")
public class DemoItem {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    private String description;
    private LocalDateTime createdAt;
}
```

### AgenticDemoController

```
GET  /agentic/demo          → 列表
GET  /agentic/demo/{id}     → 详情
POST /agentic/demo          → 创建
PUT  /agentic/demo/{id}     → 更新
DELETE /agentic/demo/{id}   → 删除
```

### AgenticHealthController

```
GET /agentic/health         → 健康检查（返回 agentic + agentrt 状态）
```

## 8. 配置要点

```properties
# --- agentic 配置 ---
server.port=5800
spring.datasource.url=jdbc:sqlite:${agentrt.root-dir}/agentic.db
spring.datasource.driver-class-name=org.sqlite.JDBC
spring.jpa.database-platform=org.hibernate.community.dialect.SQLiteDialect
spring.jpa.hibernate.ddl-auto=update

# --- agentrt runtime 配置 ---
agentrt.enabled=true
agentrt.mode=embedded
agentrt.web.base-path=/agentrt
agentrt.datasource.url=jdbc:postgresql://localhost:5434/agentrt
agentrt.datasource.driver-class-name=org.postgresql.Driver
agentrt.datasource.username=agentrt
agentrt.datasource.password=agentrt
agentrt.jpa.hibernate.ddl-auto=update

# --- LLM provider（需配置才能对话） ---
agentrt.provider.dashscope.base-url=https://dashscope.aliyuncs.com/compatible-mode/v1
agentrt.provider.dashscope.api-key=${DASHSCOPE_API_KEY}
agentrt.model=dashscope:qwen-plus
agentrt.default-agent=general
```

## 9. 验收标准

1. `mvn compile` 在根目录能同时编译 agt2java + agentic
2. `AgenticApplication` 能启动，日志显示 agentrt runtime 已初始化
3. `GET /agentic/health` 返回健康状态
4. Demo CRUD (`/agentic/demo`) 操作数据存入 SQLite 文件
5. `GET /agentrt/health` 返回 agentrt 健康状态（验证嵌入式 runtime 工作）
6. frontend 配置代理到 5800 后能正常对话
