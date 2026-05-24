# Java 版 SSE 事件协议对齐 chatmsg 前端 — 设计文档

## 背景

Java 版 (`agt2java`) 已对齐 TS 生产版的绝大多数模块（API 路由、推理引擎、工具系统、Session 管理、记忆、权限、MCP、ACP 等），但 **SSE 流事件格式与 chatmsg 前端不兼容**，导致 Java 版无法正常使用。

chatmsg 前端 **不可修改**，Java 后端必须适配其事件协议。

## 核心问题

Java 版 `StreamDispatch` 推送的 SSE 事件采用 `assistant.*` 命名体系：

```
assistant.text.start / assistant.text.delta / assistant.text.done
assistant.tool.call.start / assistant.tool.call.delta / assistant.tool.call.end
assistant.tool.result / assistant.tool.error
assistant.step.start / assistant.step.finish
assistant.reasoning.start / assistant.reasoning.delta / assistant.reasoning.end
```

chatmsg 前端 **只消费** 以下事件类型：

| 事件类型 | 用途 |
|----------|------|
| `message.part.updated` | Part 创建/更新（含 delta 增量），驱动所有 UI 渲染 |
| `message.updated` | Message Info 更新（finish/tokens/cost 等元数据） |
| `session.status` | busy/idle 状态 |
| `interact.asked/replied/rejected/timed_out` | 人机交互 |

**chatmsg 不认 `assistant.*` 事件，当前推送全部被丢弃。**

## SSE 线上格式（已验证）

chatmsg 的 `SseEventHandler` 解析逻辑：

```ts
const raw = JSON.parse(event.data)
const payload = raw.payload ?? raw
// 然后 switch(payload.type) 分发
```

SSE data 字段必须是：

```json
{"type":"message.part.updated","properties":{"part":{...},"delta":"..."}}
```

## Part/Message 类型定义（来自 TS SDK `types.gen.ts`）

### TextPart

```json
{"id":"part_001","sessionID":"sess_001","messageID":"msg_001",
 "type":"text","text":"完整文本",
 "time":{"start":1700000000000,"end":1700000000001}}
```

### ToolPart（关键字段名：`callID` 不是 `callId`，`tool` 不是 `toolName`）

ToolState 是 discriminated union：

```json
// pending — LLM 刚发出 tool call，尚未执行
{"status":"pending","input":{},"raw":"{\"file_path\":\"...\"}"}

// running — 正在执行
{"status":"running","input":{"file_path":"..."},"title":"Reading file",
 "time":{"start":1700000000000}}

// completed — 执行成功
{"status":"completed","input":{...},"output":"文件内容...","title":"Read file",
 "metadata":{},"time":{"start":...,"end":...}}

// error — 执行失败
{"status":"error","input":{...},"error":"错误信息",
 "time":{"start":...,"end":...}}
```

完整 ToolPart：
```json
{"id":"part_002","sessionID":"sess_001","messageID":"msg_001",
 "type":"tool","callID":"call_001","tool":"ReadTool",
 "state":{"status":"running",...}}
```

### StepStartPart / StepFinishPart

```json
// step-start
{"id":"part_000","sessionID":"sess_001","messageID":"msg_001",
 "type":"step-start","snapshot":null}

// step-finish
{"id":"part_099","sessionID":"sess_001","messageID":"msg_001",
 "type":"step-finish","reason":"end-turn","cost":0.005,
 "tokens":{"input":1234,"output":567,"reasoning":0,
           "cache":{"read":0,"write":0}}}
```

### ReasoningPart

```json
{"id":"part_003","sessionID":"sess_001","messageID":"msg_001",
 "type":"reasoning","text":"思考内容...",
 "time":{"start":1700000000000,"end":1700000000005}}
```

### message.updated 事件

```json
{"type":"message.updated","properties":{"info":{
  "id":"msg_001","sessionID":"sess_001","role":"assistant",
  "parentID":"msg_user_001",
  "modelID":"glm-5.1","providerID":"wxp-dashscope",
  "agent":"default","mode":"default",
  "cost":0.005,
  "tokens":{"input":1234,"output":567,"reasoning":0,
            "cache":{"read":0,"write":0}},
  "time":{"created":1700000000000,"completed":1700000000005},
  "path":{"cwd":"/project","root":"/project"}
}}}
```

### message.part.updated 事件（文本增量）

```json
{"type":"message.part.updated","properties":{
  "part":{"id":"part_001","sessionID":"sess_001","messageID":"msg_001",
          "type":"text","text":"累积的完整文本",
          "time":{"start":1700000000000}},
  "delta":"新到达的增量文本"
}}
```

## 改动范围

### 需要改的文件

| 文件 | 改动 |
|------|------|
| `prompt/StreamDispatch.java` | 完全重写 dispatch 逻辑，不推 `assistant.*` 事件，改为构造 Part 对象通过 `message.part.updated` 推送 |
| `prompt/ProcessorContext.java` | 新增 `emitPartUpdated(Part, delta)` 和 `emitMessageUpdated(Info)` 方法，按 chatmsg 格式序列化 |
| `prompt/SessionProcessor.java` | finishReason 映射（Spring AI `STOP`→TS `end-turn`, `TOOL_CALLS`→`tool-calls`） |

### 需要删的文件（死代码）

| 文件 | 原因 |
|------|------|
| `llmsdk/LlmSDK.java` | 无任何类引用，未被使用 |
| `llmsdk/LlmError.java` | 只被 LlmSDK 引用 |
| `llmsdk/LlmRecordCode.java` | 未被使用 |
| `llmsdk/LlmRecordWriter.java` | 未被使用 |
| `provider/Transform.java` | 只被 LlmSDK 引用 |
| `provider/TransformMessage.java` | 只被 Transform 委托 |
| `provider/TransformNormalize.java` | 只被 Transform 委托 |
| `provider/TransformOptions.java` | 只被 Transform 委托 |
| `provider/TransformSchema.java` | 只被 Transform 委托 |
| `provider/TransformTemperature.java` | 只被 Transform 委托 |
| `provider/TransformVariants.java` | 只被 Transform 委托 |

### 不需要动的文件

- 所有 REST API Controller — 已对齐
- `prompt/MainLoop.java` — 推理循环逻辑不变
- `prompt/PromptEntry.java` — 入口逻辑不变
- `prompt/PromptState.java` — 状态管理不变
- 工具系统（27+ tools） — 不变
- Session/Memory/Permission/MCP 等全部模块 — 不变

## 详细设计

### 1. ProcessorContext 改造

新增两个 emit 方法，直接构造 chatmsg 兼容的 SSE 数据格式：

```java
/**
 * 推送 message.part.updated 事件
 * SSE data 格式: {"type":"message.part.updated","properties":{"part":{...},"delta":"..."}}
 */
public void emitPartUpdated(MessageV2Part part, String delta) {
    Map<String, Object> properties = new LinkedHashMap<>();
    properties.put("part", part);
    if (delta != null) {
        properties.put("delta", delta);
    }
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("type", "message.part.updated");
    data.put("properties", properties);
    eventBus.broadcast("message.part.updated", data);
}

/**
 * 推送 message.updated 事件
 * SSE data 格式: {"type":"message.updated","properties":{"info":{...}}}
 */
public void emitMessageUpdated(MessageV2Info info) {
    Map<String, Object> properties = new LinkedHashMap<>();
    properties.put("info", info);
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("type", "message.updated");
    data.put("properties", properties);
    eventBus.broadcast("message.updated", data);
}
```

### 2. StreamDispatch 重写

核心改动：不再推 `assistant.*` 事件，改为维护 Part 对象并通过 `emitPartUpdated` / `emitMessageUpdated` 推送。

**流式处理流程**：

```
Flux<ChatResponse> chunk 到达
  │
  ├─ 首个 chunk 前 → emitPartUpdated(stepStartPart, null)
  │
  ├─ chunk.text 不为空 →
  │    ├─ 首次文本 → 创建 TextPart(textStarted=true) → emitPartUpdated(part, text)
  │    └─ 后续文本 → currentTextPart.text += text → emitPartUpdated(part, text)
  │
  ├─ chunk.toolCalls 不为空 →
  │    └─ 每个 toolCall →
  │         ├─ 首次出现(callID) → 创建 ToolPart(status=pending) → emitPartUpdated(part, null)
  │         └─ args 完整 → 更新 ToolPart(status=running, input=parsed) → emitPartUpdated(part, null)
  │
  └─ 流结束 →
       ├─ emitPartUpdated(textPart 最终版, null)
       ├─ emitPartUpdated(toolParts 最终版, null)
       ├─ emitPartUpdated(stepFinishPart, null)
       └─ emitMessageUpdated(assistantInfo: finish, tokens, cost)
```

**finishReason 映射**：

| Spring AI finishReason | TS SDK reason |
|------------------------|---------------|
| `STOP` | `end-turn` |
| `TOOL_CALLS` | `tool-calls` |
| `LENGTH` | `error` |
| `CONTENT_FILTER` | `error` |

### 3. MessageV2Part JSON 序列化对齐

当前 `MessagePart` 的字段已基本对齐，需要确认 Jackson 序列化输出与 TS SDK 类型一致：

- `MsgPartType` 的 `@JsonValue getValue()` 返回 `"text"`, `"tool"`, `"step-start"` 等 ✓
- `ToolStatus` 序列化需确认 — 目前是 enum，序列化为 `"PENDING"` 而非 `"pending"`
- `ToolState` 中的 `time` 字段需要序列化为 `{start, end}` 而非扁平的 `startTime`/`endTime`

**ToolState 序列化修正**：需要在 ToolState 上加 `@JsonIgnore` 隐藏 `startTime`/`endTime` getter，新增 `@JsonProperty("time")` getter 返回 `{start, end}` 对象。

### 4. ID 生成

当前 Java 版使用 `"part_" + System.nanoTime()` 生成 Part ID。TS 版使用 `Identifier.ascending("part")` 生成有序 ID。两者功能等价，不需要改动。

### 5. Reasoning 支持

Spring AI 当前不原生暴露 reasoning/thinking 流式内容。ReasoningPart 的流式推送暂时无法实现（需要等 Spring AI 扩展或通过 provider-specific 方式提取）。流结束时不推送 ReasoningPart 即可，不影响基本功能。

## 不改动的内容

- MainLoop 推理循环、分支逻辑（subtask/compaction/overflow）
- 工具执行（ToolResultHandler 在循环外层执行工具，结果通过 `message.part.updated` 推送 completed/error 状态）
- 权限审批交互（`interact.asked` 等事件格式已基本对齐）
- Session 管理、记忆、MCP 等所有其他模块

## 验证方式

改动完成后，验证步骤：

1. 启动 Java 后端服务
2. 打开 chatmsg 前端，创建新 Session
3. 发送一条简单消息（如 "hello"）
4. 观察 SSE 事件是否正常渲染：文本流式输出、步骤标记、完成状态
5. 发送一条触发工具调用的消息（如 "读取 pom.xml"）
6. 观察 ToolPart 状态流转：pending → running → completed，工具输出正常显示

## 风险与局限

1. **Reasoning 不支持** — Spring AI 不暴露 thinking/reasoning 内容，需要后续通过 provider-specific 方式提取
2. **文本时间戳** — `time.start`/`time.end` 需要手动记录，Spring AI chunk 不提供时间信息
3. **前端合并窗口 16ms** — `message.part.updated` 有合并去重，快速连续推送同一 partID 的事件只保留最后一条，这是正常行为