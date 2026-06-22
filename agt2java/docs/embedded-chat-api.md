# AgentRT 嵌入式 Chat API 对接文档

> 包路径：`com.winning.ihs.agentrt.chat.api`
>
> 适用于以 `@EnableAgentRT` 嵌入方式引入 AgentRT 的宿主应用，提供非 HTTP 的 Java API 直接调用能力。

---

## 1. 概述

### 1.1 背景

AgentRT 的 `ChatController` 提供的是 HTTP REST + SSE 接口，适合前端浏览器直接对接。但对于以嵌入方式引入的宿主应用（如医疗信息系统、桌面客户端等），走 HTTP 绕一圈不仅低效，也无法利用宿主已有的线程/会话管理能力。

本 API 将 ChatController 的核心能力以 Java 接口形式暴露，宿主通过 `AgentRTApi` 接口直接调用，通过 `ChatStateCallback` 接收 prompt 生命周期中的状态变化——无需 HTTP、无需 SSE。

### 1.2 核心能力

| 能力 | 方法 | 说明 |
|------|------|------|
| 异步对话 | `promptAsync` | 发送用户消息，通过回调接收状态 |
| 后台执行 | `promptAsyncSynthetic` | 隐藏用户文本，用于 todo 推进等场景 |
| 交互回复 | `replyInteract` | 回复 A2UI 表单 / 询问，触发 agent 恢复 |
| 交互拒绝 | `rejectInteract` | 拒绝交互请求，agent 恢复但收到拒绝信号 |
| 中止对话 | `abort` | 中止当前推理循环 |

---

## 2. 快速开始

### 2.1 引入依赖

宿主项目的 `pom.xml` 添加 AgentRT 依赖（与现有嵌入方式一致）：

```xml
<dependency>
    <groupId>com.winning.ihs</groupId>
    <artifactId>agentrt</artifactId>
    <version>${agentrt.version}</version>
</dependency>
```

### 2.2 启用 AgentRT

在宿主 Spring Boot 启动类上添加 `@EnableAgentRT` 注解：

```java
@SpringBootApplication
@EnableAgentRT
public class HostApplication {
    public static void main(String[] args) {
        SpringApplication.run(HostApplication.class, args);
    }
}
```

> `@EnableAgentRT` 会自动导入 `AgentRTAutoConfiguration`，该配置通过 `@ComponentScan("com.winning.ihs.agentrt")` 扫描所有 AgentRT 组件（包括新的 `chat.api` 包），无需额外配置。

### 2.3 配置属性

`application.yml` 中按需配置 AgentRT：

```yaml
agentrt:
  enabled: true          # 默认 true
  mode: EMBEDDED         # 嵌入模式（默认 STANDALONE）
  rootDir: /path/to/work # 工作目录
  store: db              # 存储后端（"db" 或 "file"）
  datasource:            # 如使用 db 存储，需配置数据源
    url: jdbc:postgresql://localhost:5432/agentrt
    username: agentrt
    password: agentrt
```

### 2.4 获取 API 实例

两种方式获取 `AgentRTApi` 实例：

**方式一：Spring 注入（推荐）**

```java
@Autowired
private AgentRTApi agentRTApi;
```

**方式二：静态引用（适用于无法注入的场景）**

```java
// Spring 上下文初始化后可用
AgentRTApi api = AgentRTApiImpl.INSTANCE;
```

---

## 3. ChatStateCallback — 状态回调接口

宿主实现此接口，在 `promptAsync` 调用时传入，以接收 prompt 生命周期中的状态变化通知。

### 3.1 回调方法一览

| 方法 | 类型 | 说明 | 触发时机 |
|------|------|------|----------|
| `onPromptStart` | 核心 | Prompt 开始 | `prompt.start` 事件广播 |
| `onPromptStop` | 核心 | Prompt 结束（成功或出错） | `prompt.complete` 或 `prompt_error` 事件 |
| `onA2uiForm` | 核心 | A2UI 表面表单弹出 | agent 调用 `await_surface` / `display_surface` |
| `onQuestionForm` | 核心 | 询问表单弹出 | agent 调用 `ask_question` |
| `onSessionStatus` | 扩展 | 会话忙碌/空闲状态变化 | `session.status` 事件 |
| `onMessageUpdate` | 扩展 | 流式消息片段更新 | `message.updated` / `message.part.updated` 事件 |

> **核心回调**必须实现；**扩展回调**为 `default no-op`，按需覆写。

### 3.2 方法签名详解

#### `onPromptStart(sessionID, agent, model)`

```java
void onPromptStart(String sessionID, String agent, String model);
```

- `sessionID`：会话标识
- `agent`：当前使用的 agent 名称（可能为空字符串）
- `model`：当前使用的模型标识（可能为空字符串）

#### `onPromptStop(sessionID, error, stackTrace)`

```java
void onPromptStop(String sessionID, String error, String stackTrace);
```

- `sessionID`：会话标识
- `error`：`null` 表示正常完成；非 null 为错误信息
- `stackTrace`：`null` 表示正常完成；非 null 为堆栈跟踪

> **判断成功/失败的唯一依据**：`error == null` 即成功。

#### `onA2uiForm(request, blocking)`

```java
void onA2uiForm(InteractRequest request, boolean blocking);
```

- `request`：交互请求对象，详见 [4. InteractRequest 数据结构](#4-interactrequest-数据结构)
- `blocking`：
  - `true` = `await_surface`（agent 已挂起，等待宿主回复后恢复）
  - `false` = `display_surface`（agent 继续执行，无需回复）

**blocking 检测逻辑**：通过 `A2uiCatalogResolver.findTemplate(formId)` 查询模板的 `catalogMeta.mode`：
- `mode = "blocking"` → `blocking = true`
- `mode = "display"` → `blocking = false`
- 无法解析时默认 `blocking = true`

#### `onQuestionForm(request)`

```java
void onQuestionForm(InteractRequest request);
```

- `request`：交互请求对象，`type = "question"`
- agent 已挂起，宿主必须调用 `replyInteract` 或 `rejectInteract` 使其恢复

#### `onSessionStatus(sessionID, busy)` — 扩展

```java
default void onSessionStatus(String sessionID, boolean busy) {}
```

- `busy = true`：会话进入忙碌状态（正在推理）
- `busy = false`：会话转入空闲状态

#### `onMessageUpdate(sessionID, messageType, properties)` — 扩展

```java
default void onMessageUpdate(String sessionID, String messageType, Map<String, Object> properties) {}
```

- `messageType`：`"message.updated"` 或 `"message.part.updated"`
- `properties`：事件载荷，可能包含 `info`（MessageInfo）、`part`（MessagePart）、`delta`（增量文本）等字段

### 3.3 线程安全注意事项

> **回调在 GlobalBus 广播线程上触发**，非调用者线程，也非 executor 线程。

回调实现必须线程安全。如需更新 UI，宿主应在回调内自行 dispatch 到 UI 线程：

```java
// Swing
SwingUtilities.invokeLater(() -> updateUI(...));

// JavaFX
Platform.runLater(() -> updateUI(...));

// Android
runOnUiThread(() -> updateUI(...));
```

---

## 4. InteractRequest 数据结构

当 `onA2uiForm` 或 `onQuestionForm` 被触发时，回调参数为 `InteractRequest` 对象，包含以下字段：

| 字段 | 类型 | 说明 |
|------|------|------|
| `requestID` | `String` | 请求唯一标识（如 `surface_xxxx`、`question_xxxx`），**回复/拒绝时必须传入此值** |
| `sessionID` | `String` | 所属会话 ID |
| `type` | `String` | 交互类型：`"surface"` 或 `"question"` |
| `surfaceId` | `String` | 表面标识（surface 场景） |
| `payload` | `Map<String, Object>` | 请求载荷 |
| `toolContext` | `ToolContext` | 工具调用上下文（messageID + callID），用于内部关联 |
| `status` | `String` | 状态：`"pending"` → `"replied"` / `"rejected"` / `"timed_out"` |
| `replyData` | `Map<String, Object>` | 用户回复数据（回复后填充） |
| `createdAt` | `long` | 创建时间戳 |

### 4.1 Surface 场景 payload

`type = "surface"` 时 `payload` 包含：

```json
{
  "formId": "diagnosis_confirm",    // 表单模板 ID
  "header": "请确认诊断结果",        // 表单标题（await_surface 有此字段）
  "data": { ... },                  // 表单初始数据
  "a2uiParams": { ... }             // 表单渲染参数
}
```

> `header` 字段是区分 `await_surface` 与 `display_surface` 的辅助线索：`await_surface` 有 `header`，`display_surface` 通常没有。但**blocking 判断应以 `onA2uiForm` 的 `blocking` 参数为准**。

### 4.2 Question 场景 payload

`type = "question"` 时 `payload` 包含：

```json
{
  "questions": [
    { "id": "q1", "text": "是否继续？", "type": "confirm" }
  ],
  "header": "需要确认"
}
```

---

## 5. AgentRTApi — 接口方法详解

### 5.1 promptAsync（完整参数版）

```java
void promptAsync(String sessionID, String content, String agent, String modelId,
                 String extraSystemPrompt, String workspaceDir,
                 String userId, String providerId,
                 ChatStateCallback callback);
```

| 参数 | 类型 | 说明 | 默认值 |
|------|------|------|--------|
| `sessionID` | `String` | 会话标识（**必须已存在或已创建**） | 无默认 |
| `content` | `String` | 用户消息文本 | 无默认 |
| `agent` | `String` | agent 名称 | `null` = 默认 agent |
| `modelId` | `String` | 模型标识，格式 `"providerId/modelKey"` | `null` = 默认模型 |
| `extraSystemPrompt` | `String` | 附加系统提示（追加到 agent 系统提示尾部） | `null` = 无附加 |
| `workspaceDir` | `String` | 工作目录 | `null` = 依次取 InstanceContext → Session.directory → Instance.directory() |
| `userId` | `String` | 用户标识 | `null` = system |
| `providerId` | `String` | LLM provider 标识 | `null` = 从 modelId 解析 |
| `callback` | `ChatStateCallback` | 状态回调（必须线程安全） | 无默认 |

**行为**：
1. 立即注册 GlobalBus/Bus 监听器（确保不遗漏事件）
2. 将 prompt 提交到 daemon 线程池执行
3. 调用者立即返回，无结果值
4. 所有状态通过 `callback` 推送
5. `prompt.complete` 或 `prompt_error` 触发后自动清理监听器

### 5.2 promptAsync（简化版）

```java
void promptAsync(String sessionID, String content, String agent, String modelId,
                 ChatStateCallback callback);
```

`userId`、`providerId`、`workspaceDir`、`extraSystemPrompt` 全部使用默认值（`null`）。

### 5.3 promptAsyncSynthetic

```java
void promptAsyncSynthetic(String sessionID, String content, String agent, String modelId,
                          String extraSystemPrompt, String workspaceDir,
                          String userId, String providerId,
                          ChatStateCallback callback);
```

与 `promptAsync` 行为一致，但使用 **synthetic（隐藏）用户消息**：
- 模型可以看到输入文本，但**不在会话区展示为用户消息气泡**
- 适用于后台执行场景（如 todo 自动推进、定时任务触发）

### 5.4 replyInteract

```java
boolean replyInteract(String requestID, Map<String, Object> replyData);
```

- `requestID`：来自 `onA2uiForm` / `onQuestionForm` 回调中的 `InteractRequest.getRequestID()`
- `replyData`：回复数据
  - surface 场景：`Map.of("answers", Map.of("field1", "value1", ...))`
  - question 场景：`Map.of("answers", List.of(List.of("yes")))`
- 返回值：`true` = 回复被接受，agent 恢复执行；`false` = 请求已被处理或不存在

**调用后 agent 自动恢复**——`InteractService` 会异步触发 `ResumeWorker`，重新进入 MainLoop。

### 5.5 rejectInteract

```java
boolean rejectInteract(String requestID);
```

- `requestID`：来自回调中的 `InteractRequest.getRequestID()`
- 返回值：`true` = 拒绝被接受，agent 恢复但收到拒绝信号；`false` = 请求已被处理或不存在

### 5.6 abort

```java
void abort(String sessionID);
```

- 中止当前推理循环
- 会话转入空闲状态
- `onPromptStop` 回调将被触发（`error` 包含中止信息）

---

## 6. 状态回调时序图

### 6.1 正常对话流程（无交互）

```
宿主                    AgentRTApiImpl              ChatService/MainLoop
 │                           │                            │
 │──promptAsync──>           │                            │
 │                           │──注册监听器──>GlobalBus     │
 │                           │──executor.submit──>         │
 │                           │                            │──prompt──>
 │                           │                            │
 │<──onPromptStart──<────────│<──prompt.start────<────────│
 │                           │                            │  ... agent 推理 ...
 │                           │                            │
 │<──onPromptStop(null,null)<│<──prompt.complete──<───────│
 │                           │──清理监听器──>              │
```

### 6.2 带 A2UI 交互的对话流程

```
宿主                    AgentRTApiImpl              ChatService/MainLoop
 │                           │                            │
 │──promptAsync──>           │                            │
 │                           │──注册监听器──>GlobalBus     │
 │                           │──executor.submit──>         │
 │                           │                            │──prompt──>
 │                           │                            │
 │<──onPromptStart──<────────│<──prompt.start────<────────│
 │                           │                            │  ... agent 推理 ...
 │                           │                            │──await_surface──>
 │                           │                            │  (agent 挂起)
 │<──onA2uiForm(req,true)──<│<──interact.asked──<────────│
 │                           │                            │
 │──replyInteract──>         │──InteractService──>        │
 │                           │                            │──ResumeWorker──>
 │                           │                            │  ... agent 继续 ...
 │                           │                            │
 │<──onPromptStop(null,null)<│<──prompt.complete──<───────│
 │                           │──清理监听器──>              │
```

### 6.3 出错流程

```
宿主                    AgentRTApiImpl              ChatService/MainLoop
 │                           │                            │
 │──promptAsync──>           │                            │
 │                           │──注册监听器──>GlobalBus     │
 │                           │──executor.submit──>         │
 │                           │                            │──prompt──>
 │                           │                            │
 │<──onPromptStart──<────────│<──prompt.start────<────────│
 │                           │                            │  ... 推理出错 ...
 │                           │                            │
 │<──onPromptStop(err,st)<──│<──prompt_error────<─────────│
 │                           │──清理监听器──>              │
```

---

## 7. 监听器生命周期

### 7.1 注册时机

`promptAsync` 在提交 prompt **之前**注册监听器，确保从 `prompt.start` 开始不遗漏任何事件。

### 7.2 清理时机

`onPromptStop` 回调触发后**自动清理**所有监听器（`GlobalBus.off` + `Bus.unsubscribe`）。宿主无需手动管理。

### 7.3 监听器与 sessionID 的关系

每个 `promptAsync` 调用注册一组独立的监听器，按 `sessionID` 过滤。多个 session 可并发使用不同的 callback，互不干扰。

### 7.4 并发安全

- 同一 sessionID 上不应同时发起两个 `promptAsync`（第二个会被 `SessionStateTracker` 拒绝，回调收到 409 错误）
- 不同 sessionID 的 `promptAsync` 可并发执行

---

## 8. 完整示例

### 8.1 最简对话

```java
@Autowired
AgentRTApi api;

// 创建会话（使用 SessionService 或 SessionController）
String sessionID = "ses_consult_001";

api.promptAsync(sessionID, "请分析患者张三的检验报告", null, null, new ChatStateCallback() {
    @Override
    public void onPromptStart(String sid, String agent, String model) {
        System.out.println("▶ Prompt 开始: " + sid + " agent=" + agent);
    }

    @Override
    public void onPromptStop(String sid, String error, String stackTrace) {
        if (error == null) {
            System.out.println("✓ Prompt 完成: " + sid);
        } else {
            System.out.println("✗ Prompt 出错: " + sid + " → " + error);
        }
    }

    @Override
    public void onA2uiForm(InteractRequest request, boolean blocking) {
        // 此场景无交互，但仍需实现
    }

    @Override
    public void onQuestionForm(InteractRequest request) {
        // 此场景无交互，但仍需实现
    }
});
```

### 8.2 带交互的对话（自动回复）

```java
api.promptAsync(sessionID, "请为患者生成治疗方案", "coordinator", null, new ChatStateCallback() {
    @Override
    public void onPromptStart(String sid, String agent, String model) {
        log.info("开始生成治疗方案: session={}, agent={}", sid, agent);
    }

    @Override
    public void onPromptStop(String sid, String error, String stackTrace) {
        if (error == null) {
            log.info("治疗方案生成完成: {}", sid);
        } else {
            log.error("治疗方案生成失败: {} → {}", sid, error);
        }
    }

    @Override
    public void onA2uiForm(InteractRequest request, boolean blocking) {
        String requestID = request.getRequestID();
        String formId = (String) request.getPayload().get("formId");
        log.info("A2UI 表单弹出: requestID={}, formId={}, blocking={}", requestID, formId, blocking);

        if (blocking) {
            // agent 已挂起，需要回复才能恢复
            Map<String, Object> answers = Map.of(
                "diagnosis_confirmed", true,
                "treatment_plan", "方案A"
            );
            boolean accepted = api.replyInteract(requestID, Map.of("answers", answers));
            log.info("回复结果: accepted={}", accepted);
        } else {
            // display_surface，agent 继续执行，无需回复
            log.info("非阻塞表单，仅展示，无需回复");
        }
    }

    @Override
    public void onQuestionForm(InteractRequest request) {
        String requestID = request.getRequestID();
        log.info("询问弹出: requestID={}", requestID);

        // 回复询问
        boolean accepted = api.replyInteract(requestID,
            Map.of("answers", List.of(List.of("同意继续")));
        log.info("回复结果: accepted={}", accepted);
    }
});
```

### 8.3 带交互的对话（拒绝）

```java
@Override
public void onQuestionForm(InteractRequest request) {
    String requestID = request.getRequestID();
    log.info("询问弹出: requestID={}, 拒绝该操作");

    boolean accepted = api.rejectInteract(requestID);
    log.info("拒绝结果: accepted={}", accepted);
}
```

### 8.4 后台执行（synthetic）

```java
// 用于 todo 自动推进等场景，用户消息不会在会话区显示
api.promptAsyncSynthetic(sessionID, "执行所有待办任务", "build", null,
    null, "/path/to/workspace", null, null,
    new ChatStateCallback() {
        @Override public void onPromptStart(String sid, String agent, String model) {
            log.info("后台任务开始: {}", sid);
        }
        @Override public void onPromptStop(String sid, String error, String stackTrace) {
            log.info("后台任务结束: {} error={}", sid, error);
        }
        @Override public void onA2uiForm(InteractRequest req, boolean blocking) {
            // 后台场景通常不涉及交互，但仍需实现
            if (blocking) api.rejectInteract(req.getRequestID());
        }
        @Override public void onQuestionForm(InteractRequest req) {
            api.rejectInteract(req.getRequestID());
        }
    });
```

### 8.5 使用扩展回调（流式文本 + 会话状态）

```java
api.promptAsync(sessionID, "请生成诊断报告", null, null, new ChatStateCallback() {
    @Override public void onPromptStart(String sid, String agent, String model) {
        view.showLoading();
    }

    @Override public void onPromptStop(String sid, String error, String stackTrace) {
        view.hideLoading();
    }

    @Override public void onA2uiForm(InteractRequest req, boolean blocking) {
        if (blocking) {
            view.showA2uiForm(req.getRequestID(), req.getPayload(), () -> {
                // 用户点击确认后的回调
                Map<String, Object> formData = view.getFormData();
                api.replyInteract(req.getRequestID(), Map.of("answers", formData));
            });
        }
    }

    @Override public void onQuestionForm(InteractRequest req) {
        view.showQuestionDialog(req.getRequestID(), req.getPayload(), (answer) -> {
            api.replyInteract(req.getRequestID(), Map.of("answers", List.of(List.of(answer))));
        });
    }

    // ── 扩展回调 ──

    @Override public void onSessionStatus(String sid, boolean busy) {
        // 更新 UI 状态指示器
        SwingUtilities.invokeLater(() -> statusIndicator.setBusy(busy));
    }

    @Override public void onMessageUpdate(String sid, String messageType, Map<String, Object> properties) {
        if ("message.part.updated".equals(messageType)) {
            Object delta = properties.get("delta");
            if (delta instanceof String text) {
                // 流式文本追加到 UI
                SwingUtilities.invokeLater(() -> chatView.appendText(text));
            }
        }
    }
});
```

### 8.6 中止对话

```java
// 用户点击"停止"按钮
api.abort(sessionID);

// onPromptStop 回调会自动触发，error 包含中止信息
```

---

## 9. 参数默认值与工作目录解析

### 9.1 参数默认值

| 参数 | null 时的默认行为 |
|------|-------------------|
| `agent` | 使用会话绑定的默认 agent |
| `modelId` | 使用会话绑定的默认模型 |
| `extraSystemPrompt` | 不追加额外系统提示 |
| `workspaceDir` | 见 9.2 |
| `userId` | 设置为 `null`（system） |
| `providerId` | 设置为 `null` |

### 9.2 工作目录解析优先级

`workspaceDir = null` 时按以下优先级解析：

1. **方法参数 `workspaceDir`** — 非 null 时直接使用
2. **InstanceContext ThreadLocal** — 当前线程绑定的目录
3. **Session.directory** — 从 `SessionService` 查询会话记录中的目录字段
4. **Instance.directory()** — 全局默认目录（`agentrt.rootDir` 或 `user.dir`）

---

## 10. 与 HTTP 接口的对应关系

| HTTP 接口 | 嵌入式 API 方法 | 差异 |
|-----------|-----------------|------|
| `POST /session/{id}/message` | `promptAsync(sessionID, content, ...)` | HTTP 同步返回 Result；API 异步回调 |
| `POST /session/{id}/prompt_stream` | `promptAsync + onMessageUpdate` | HTTP 用 SSE emitter；API 用 callback |
| `POST /session/{id}/prompt_async` | `promptAsync` | 行为一致，但 API 有 callback |
| `POST /session/{id}/todo/execute_async` | `promptAsyncSynthetic` | HTTP 无状态回调；API 有 callback |
| `POST /interact/{reqID}/reply` | `replyInteract(requestID, data)` | 行为一致 |
| `POST /interact/{reqID}/reject` | `rejectInteract(requestID)` | 行为一致 |
| `POST /session/{id}/abort` | `abort(sessionID)` | 行为一致 |
| `POST /session/{id}/init` | — | 暂不提供（宿主可通过 SessionService 直接创建） |
| `POST /session/{id}/command` | — | 暂不提供（宿主可直接调用 ChatService） |
| `POST /session/{id}/shell` | — | 暂不提供（宿主可直接调用 PromptShell） |

---

## 11. 事件映射内部机制

宿主通常不需要关心内部事件机制，但了解映射关系有助于排查问题：

| 回调方法 | 事件订阅路径 | 事件字符串 | 载荷类型 |
|----------|-------------|-----------|---------|
| `onPromptStart` | `GlobalBus.on` | `"prompt.start"` | `GlobalBusEventPayload → properties Map` |
| `onPromptStop` (成功) | `GlobalBus.on` | `"prompt.complete"` | `GlobalBusEventPayload → properties Map` |
| `onPromptStop` (出错) | `GlobalBus.on` | `"prompt_error"` + `"prompt.error"` | `GlobalBusEventPayload → properties Map` |
| `onA2uiForm` | `Bus.subscribe` | `InteractService.Asked` | `InteractRequest` 直接对象 |
| `onQuestionForm` | `Bus.subscribe` | `InteractService.Asked` | `InteractRequest` 直接对象 |
| `onSessionStatus` | `GlobalBus.on` | `"session.status"` | `GlobalBusEventPayload → properties Map` |
| `onMessageUpdate` | `GlobalBus.on` | `"message.updated"` + `"message.part.updated"` | `GlobalBusEventPayload → properties Map` |

> **prompt_error 双名监听**：MainLoopRunner 和 ChatController 广播 `"prompt_error"`（下划线），RetryHandler 通过 ctx.emit 广播 `"prompt.error"`（点号）。实现类同时监听两个事件名，合并映射到 `onPromptStop`。

---

## 12. 常见问题

### Q1: 回调是在哪个线程触发的？

回调在 **GlobalBus 广播线程**上触发——通常是 `MainLoopRunner` 的 prompt 线程或 `InteractService` 的请求线程。宿主如需更新 UI，必须在回调内自行 dispatch 到 UI 线程。

### Q2: 同一 sessionID 能并发多个 promptAsync 吗？

不能。`SessionStateTracker` 会检测会话忙碌状态，第二个 promptAsync 的 `onPromptStop` 回调会收到 `"Session busy"` 错误。不同 sessionID 的 promptAsync 可以并发执行。

### Q3: 不回复 A2UI 交互会怎样？

如果 `blocking = true`（await_surface 或 ask_question），agent 会一直挂起，直到：
- 宿主调用 `replyInteract` 或 `rejectInteract` 使其恢复
- 宿主调用 `abort` 中止整个 prompt
- 交互超时（如果配置了 timeoutAt）

### Q4: display_surface（blocking=false）的表单需要回复吗？

不需要。agent 在 `display_surface` 后继续执行，宿主仅需展示表单内容即可。但仍可以调用 `replyInteract`（如果需要收集用户反馈）。

### Q5: 监听器什么时候被清理？

`prompt.complete` 或 `prompt_error` 触发时，实现类在调用 `onPromptStop` 回调后**自动清理**所有监听器。宿主无需手动管理。

### Q6: 如何在非 Spring 环境中使用？

AgentRT 当前设计依赖 Spring Boot（`@Component`、`@PostConstruct`、`@Autowired`）。如果宿主不使用 Spring，需要手动初始化 AgentRT 各组件，并确保 `AgentRTApiImpl.INSTANCE` 在 AgentRT 初始化后被设置。

### Q7: 如何获取对话结果文本？

通过 `onMessageUpdate` 扩展回调接收流式文本片段，在宿主侧拼接完整回复。或通过 `MessageService.INSTANCE.getMessages(sessionID)` 在 `onPromptStop` 后查询完整消息历史。

---

## 13. 包结构

```
com.winning.ihs.agentrt.chat.api
├── AgentRTApi.java          // 嵌入式 API 接口
├── ChatStateCallback.java   // 状态回调接口
└── AgentRTApiImpl.java      // API 实现类（@Component）
```

与现有包的关系：
- 委托 `chat.service.ChatService` — prompt 执行
- 委托 `core.interact.InteractService` — 交互回复/拒绝
- 使用 `base.utils.GlobalBus` + `base.utils.Bus` — 事件监听
- 使用 `tools.a2ui.A2uiCatalogResolver` — blocking 检测
