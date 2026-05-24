# SSE 事件协议对齐 chatmsg — 实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 重写 StreamDispatch SSE 推送逻辑，使 Java 后端与 chatmsg 前端事件协议兼容

**Architecture:** 删除 llmsdk/ 和 provider/Transform*.java 死代码，修复 MessageV2 的 Jackson 序列化以匹配 TS SDK 类型，在 ProcessorContext 增加 chatmsg 兼容的 emit 方法，重写 StreamDispatch 不再推送 `assistant.*` 事件而改用 `message.part.updated` + `message.updated`

**Tech Stack:** Java 17, Spring Boot 3.4.5, Spring AI 1.1.0, Jackson, Spring WebFlux (Flux)

---

### Task 1: 删除 llmsdk/ 死代码

**Files:**
- Delete: `src/main/java/com/winning/ihs/agentrt/llmsdk/LlmSDK.java`
- Delete: `src/main/java/com/winning/ihs/agentrt/llmsdk/LlmError.java`
- Delete: `src/main/java/com/winning/ihs/agentrt/llmsdk/LlmRecordCode.java`
- Delete: `src/main/java/com/winning/ihs/agentrt/llmsdk/LlmRecordWriter.java`

- [ ] **Step 1: 删除 llmsdk 包下全部文件**

```bash
rm src/main/java/com/winning/ihs/agentrt/llmsdk/LlmSDK.java
rm src/main/java/com/winning/ihs/agentrt/llmsdk/LlmError.java
rm src/main/java/com/winning/ihs/agentrt/llmsdk/LlmRecordCode.java
rm src/main/java/com/winning/ihs/agentrt/llmsdk/LlmRecordWriter.java
```

- [ ] **Step 2: 验证编译通过**

```bash
cd /Users/admin/Documents/agentrt/agt2java && mvn compile -q 2>&1 | tail -5
```

Expected: BUILD SUCCESS

- [ ] **Step 3: 删除空目录**

```bash
rmdir src/main/java/com/winning/ihs/agentrt/llmsdk/
```

- [ ] **Step 4: Commit**

```bash
git add -A
git commit -m "$(cat <<'EOF'
chore: 删除 llmsdk/ 死代码包（未被任何类引用）
EOF
)"
```

---

### Task 2: 删除 provider/Transform*.java 死代码

**Files:**
- Delete: `src/main/java/com/winning/ihs/agentrt/provider/Transform.java`
- Delete: `src/main/java/com/winning/ihs/agentrt/provider/TransformMessage.java`
- Delete: `src/main/java/com/winning/ihs/agentrt/provider/TransformNormalize.java`
- Delete: `src/main/java/com/winning/ihs/agentrt/provider/TransformOptions.java`
- Delete: `src/main/java/com/winning/ihs/agentrt/provider/TransformSchema.java`
- Delete: `src/main/java/com/winning/ihs/agentrt/provider/TransformTemperature.java`
- Delete: `src/main/java/com/winning/ihs/agentrt/provider/TransformVariants.java`

- [ ] **Step 1: 删除 7 个 Transform 文件**

```bash
rm src/main/java/com/winning/ihs/agentrt/provider/Transform.java
rm src/main/java/com/winning/ihs/agentrt/provider/TransformMessage.java
rm src/main/java/com/winning/ihs/agentrt/provider/TransformNormalize.java
rm src/main/java/com/winning/ihs/agentrt/provider/TransformOptions.java
rm src/main/java/com/winning/ihs/agentrt/provider/TransformSchema.java
rm src/main/java/com/winning/ihs/agentrt/provider/TransformTemperature.java
rm src/main/java/com/winning/ihs/agentrt/provider/TransformVariants.java
```

- [ ] **Step 2: 验证编译通过**

```bash
cd /Users/admin/Documents/agentrt/agt2java && mvn compile -q 2>&1 | tail -5
```

Expected: BUILD SUCCESS

- [ ] **Step 3: Commit**

```bash
git add -A
git commit -m "$(cat <<'EOF'
chore: 删除 provider/Transform*.java 死代码（仅被已删除的 LlmSDK 引用）
EOF
)"
```

---

### Task 3: 修复 ToolState Jackson 序列化

**Files:**
- Modify: `src/main/java/com/winning/ihs/agentrt/session/MessageV2.java` — ToolStatus 枚举和 ToolState 类

**问题：**
1. `ToolStatus` enum 序列化为 `"PENDING"` 大写，chatmsg 期望 `"pending"` 小写
2. `ToolState` 的 `startTime`/`endTime` 序列化为扁平字段，chatmsg 期望嵌套 `time: {start, end}`

- [ ] **Step 1: 给 ToolStatus 枚举添加 @JsonValue 小写序列化**

当前代码（`MessageV2.java:61-66`）：
```java
public enum ToolStatus {
    PENDING,    // Tool call received, not yet executing
    RUNNING,    // Tool is currently executing
    COMPLETED,  // Tool finished successfully with output
    ERROR       // Tool execution failed
}
```

替换为：
```java
public enum ToolStatus {
    PENDING,    // Tool call received, not yet executing
    RUNNING,    // Tool is currently executing
    COMPLETED,  // Tool finished successfully with output
    ERROR;      // Tool execution failed

    @JsonValue
    public String getValue() {
        return name().toLowerCase();
    }
}
```

- [ ] **Step 2: 给 ToolState 添加 time 嵌套序列化，隐藏扁平字段**

在 ToolState 类中（`getEndTime()` 方法之后 `getStatus()` 之前），新增：

```java
/** 嵌套 time 对象序列化 — 对齐 TS SDK time: { start, end } */
@JsonProperty("time")
public Map<String, Long> getTime() {
    Map<String, Long> time = new LinkedHashMap<>();
    if (startTime != null) time.put("start", startTime);
    if (endTime != null) time.put("end", endTime);
    return time;
}

/** 隐藏扁平的 startTime，走嵌套 time.start 序列化 */
@JsonIgnore
public Long getStartTime() { return startTime; }

/** 隐藏扁平的 endTime，走嵌套 time.end 序列化 */
@JsonIgnore
public Long getEndTime() { return endTime; }
```

- [ ] **Step 3: 验证编译通过**

```bash
cd /Users/admin/Documents/agentrt/agt2java && mvn compile -q 2>&1 | tail -5
```

Expected: BUILD SUCCESS

- [ ] **Step 4: Commit**

```bash
git add -A
git commit -m "$(cat <<'EOF'
fix: 修复 ToolState/ToolStatus Jackson 序列化对齐 TS SDK 格式

- ToolStatus enum 添加 @JsonValue 小写输出 (pending/running/completed/error)
- ToolState 的 startTime/endTime 序列化为嵌套 time: {start, end}
EOF
)"
```

---

### Task 4: ProcessorContext 新增 chatmsg 兼容的 emit 方法

**Files:**
- Modify: `src/main/java/com/winning/ihs/agentrt/prompt/ProcessorContext.java`

- [ ] **Step 1: 在 ProcessorContext 类中新增两个 emit 方法**

在现有的 `emit` 方法之后（第 114 行之后），新增：

```java
/**
 * 推送 message.part.updated 事件 — chatmsg 兼容格式。
 * SSE data: {"type":"message.part.updated","properties":{"part":{...},"delta":"..."}}
 *
 * @param part  完整的 Part 对象（会被 Jackson 序列化为 JSON）
 * @param delta 文本增量（仅 TextPart 有值，tool/step 等为 null）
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
    getEventBus().broadcast("message.part.updated", data);
}

/**
 * 推送 message.updated 事件 — chatmsg 兼容格式。
 * SSE data: {"type":"message.updated","properties":{"info":{...}}}
 *
 * @param info 完整的 Message Info 对象（含 finish/tokens/cost/model/agent/path 等）
 */
public void emitMessageUpdated(MessageV2Info info) {
    Map<String, Object> properties = new LinkedHashMap<>();
    properties.put("info", info);
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("type", "message.updated");
    data.put("properties", properties);
    getEventBus().broadcast("message.updated", data);
}
```

- [ ] **Step 2: 验证编译通过**

```bash
cd /Users/admin/Documents/agentrt/agt2java && mvn compile -q 2>&1 | tail -5
```

Expected: BUILD SUCCESS

- [ ] **Step 3: Commit**

```bash
git add -A
git commit -m "$(cat <<'EOF'
feat: ProcessorContext 新增 emitPartUpdated/emitMessageUpdated 方法

按 chatmsg 前端期望的 SSE 格式推送事件:
- emitPartUpdated: {"type":"message.part.updated","properties":{"part":...,"delta":...}}
- emitMessageUpdated: {"type":"message.updated","properties":{"info":...}}
EOF
)"
```

---

### Task 5: 重写 StreamDispatch

**Files:**
- Modify: `src/main/java/com/winning/ihs/agentrt/prompt/StreamDispatch.java`

这是核心改动。完全替换 StreamDispatch 的内容。

- [ ] **Step 1: 重写 StreamDispatch.java**

将 `StreamDispatch.java` 的全部内容替换为：

```java
package com.winning.ihs.agentrt.prompt;

import com.winning.ihs.agentrt.session.MessageV2;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.messages.AssistantMessage;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 流事件分发器 — 消费 Spring AI Flux&lt;ChatResponse&gt;，
 * 按 chatmsg 前端兼容格式推送 message.part.updated / message.updated 事件。
 *
 * 不再推送 assistant.* 事件。每个 Part 状态变化时推送完整的 Part 对象，
 * chatmsg 前端通过 part.type + part.state.status 自行判断渲染方式。
 */
public class StreamDispatch {

    private static final com.winning.ihs.agentrt.base.Log.Logger log =
            com.winning.ihs.agentrt.base.Log.create(Map.of("service", "prompt"));

    public record Result(
            boolean hasToolCalls,
            String fullText,
            List<MessageV2Part> toolCallParts,
            Usage usage
    ) {}

    /**
     * 消费 Flux&lt;ChatResponse&gt;，构造 Part 对象，推送 message.part.updated 事件。
     */
    public Result dispatch(Flux<ChatResponse> flux, ProcessorContext ctx) {
        String sessionID = ctx.getSessionID();
        String messageID = ctx.getAssistantMessage().getInfo().getId();
        long streamStartTime = System.currentTimeMillis();

        // === 1. 推送 step-start Part ===
        MessageV2Part stepStartPart = MessageV2Part.stepStartPart(
                "part_" + System.nanoTime(), sessionID, messageID, null);
        ctx.emitPartUpdated(stepStartPart, null);

        // === 2. 消费流 ===
        StringBuilder textAccumulator = new StringBuilder();
        StringBuilder deltaAccumulator = new StringBuilder();
        MessageV2Part currentTextPart = null;
        boolean textStarted = false;
        java.util.concurrent.atomic.AtomicReference<Usage> lastUsageRef =
                new java.util.concurrent.atomic.AtomicReference<>();
        // toolcalls: callID → Part (由 ctx.getOrCreateToolCall 管理)
        List<MessageV2Part> completedToolParts = new ArrayList<>();

        flux.toStream().forEach(chunk -> {
            if (ctx.isAborted()) return;

            if (chunk == null || chunk.getResult() == null) return;
            AssistantMessage msg = chunk.getResult().getOutput();

            // --- 文本处理 ---
            String text = msg.getText();
            if (text != null && !text.isEmpty()) {
                deltaAccumulator.append(text);
                textAccumulator.append(text);

                if (!textStarted) {
                    textStarted = true;
                    currentTextPart = MessageV2Part.builder()
                            .type(MessageV2PartType.TEXT)
                            .id("part_" + System.nanoTime())
                            .sessionID(sessionID)
                            .messageID(messageID)
                            .text(textAccumulator.toString())
                            .build();
                } else if (currentTextPart != null) {
                    currentTextPart.setText(textAccumulator.toString());
                }

                if (currentTextPart != null) {
                    ctx.emitPartUpdated(currentTextPart, text);
                }
            }

            // --- 工具调用处理 ---
            if (msg.getToolCalls() != null && !msg.getToolCalls().isEmpty()) {
                for (AssistantMessage.ToolCall tc : msg.getToolCalls()) {
                    String callId = tc.id();
                    String toolName = tc.name();
                    String args = tc.arguments();

                    MessageV2Part existing = ctx.getOrCreateToolCall(callId, toolName);

                    if (args != null && !args.isEmpty()) {
                        if (looksLikeCompleteArgs(args)) {
                            // 完整 args → running 状态
                            Map<String, Object> parsed = parseArgsToMap(args);
                            MessageV2Part running = MessageV2Part.builder()
                                    .type(MessageV2PartType.TOOL)
                                    .id(existing.getId())
                                    .sessionID(sessionID)
                                    .messageID(messageID)
                                    .callID(callId)
                                    .tool(toolName)
                                    .state(MessageV2.ToolState.running(parsed))
                                    .build();
                            ctx.updateToolCall(callId, running);
                            ctx.emitPartUpdated(running, null);
                        } else {
                            // 片段 → pending 状态，累积 raw
                            String currentRaw = existing.getState() != null
                                    && existing.getState().getRaw() != null
                                    ? existing.getState().getRaw() : "";
                            String newRaw = currentRaw + args;

                            MessageV2Part pending = MessageV2Part.builder()
                                    .type(MessageV2PartType.TOOL)
                                    .id(existing.getId())
                                    .sessionID(sessionID)
                                    .messageID(messageID)
                                    .callID(callId)
                                    .tool(toolName)
                                    .state(MessageV2.ToolState.pending(
                                            existing.getState() != null
                                                    ? existing.getState().getInput() : Map.of(),
                                            newRaw))
                                    .build();
                            ctx.updateToolCall(callId, pending);
                            ctx.emitPartUpdated(pending, null);
                        }
                    } else {
                        // 只有 name+id，无 args → pending 状态（首次出现）
                        ctx.emitPartUpdated(existing, null);
                    }
                }
            }

            // --- 捕获 usage ---
            if (chunk.getMetadata() != null && chunk.getMetadata().getUsage() != null) {
                lastUsageRef.set(chunk.getMetadata().getUsage());
            }
        });

        // === 3. 流结束 — 推送最终状态 ===

        String fullText = textAccumulator.toString().trim();

        // 3a. 文本 Part 最终版
        if (currentTextPart != null) {
            currentTextPart.setText(fullText);
            ctx.emitPartUpdated(currentTextPart, null);
            ctx.getAssistantMessage().getParts().add(currentTextPart);
        }

        // 3b. 收集工具调用 Part
        for (MessageV2Part tp : ctx.getToolcalls().values()) {
            completedToolParts.add(tp);
            // 将 tool Part 也加入 assistantMessage
            if (!ctx.getAssistantMessage().getParts().contains(tp)) {
                ctx.getAssistantMessage().getParts().add(tp);
            }
        }

        // 3c. 推送 step-finish Part
        Usage lastUsage = lastUsageRef.get();
        MessageV2.TokenUsage tokenUsage = buildTokenUsage(lastUsage);
        double cost = estimateCost(tokenUsage, ctx.getModelId());

        MessageV2Part stepFinishPart = MessageV2Part.builder()
                .type(MessageV2PartType.STEP_FINISH)
                .id("part_" + System.nanoTime())
                .sessionID(sessionID)
                .messageID(messageID)
                .reason(ctx.getAssistantMessage().getInfo().getFinish() != null
                        ? ctx.getAssistantMessage().getInfo().getFinish() : "end-turn")
                .cost(cost)
                .tokens(tokenUsage)
                .build();
        ctx.emitPartUpdated(stepFinishPart, null);
        ctx.getAssistantMessage().getParts().add(stepFinishPart);

        // 3d. 推送 message.updated（完整 Message Info）
        MessageV2Info info = ctx.getAssistantMessage().getInfo();
        info.setCompletedAt(System.currentTimeMillis());
        info.setUpdatedAt(System.currentTimeMillis());
        info.setCost(cost);
        info.setTokens(tokenUsage);
        ctx.emitMessageUpdated(info);

        boolean hasToolCalls = !completedToolParts.isEmpty();
        return new Result(hasToolCalls, fullText, completedToolParts, lastUsage);
    }

    // ===== 辅助方法 =====

    private boolean looksLikeCompleteArgs(String args) {
        String trimmed = args.trim();
        return trimmed.startsWith("{") && trimmed.endsWith("}");
    }

    private Map<String, Object> parseArgsToMap(String argsJson) {
        if (argsJson == null || argsJson.isEmpty()) return Map.of();
        try {
            com.fasterxml.jackson.databind.ObjectMapper mapper =
                    new com.fasterxml.jackson.databind.ObjectMapper();
            return mapper.readValue(argsJson,
                    new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
        } catch (Exception e) {
            log.warn("Failed to parse tool args JSON: {}", e.getMessage());
            return Map.of("_rawArgs", argsJson);
        }
    }

    private MessageV2.TokenUsage buildTokenUsage(Usage usage) {
        if (usage == null) {
            return MessageV2.TokenUsage.builder()
                    .input(0).output(0).reasoning(0)
                    .cache(MessageV2.CacheTokens.builder().read(0).write(0).build())
                    .build();
        }
        return MessageV2.TokenUsage.builder()
                .input(usage.getPromptTokens() != null ? usage.getPromptTokens().intValue() : 0)
                .output(usage.getCompletionTokens() != null ? usage.getCompletionTokens().intValue() : 0)
                .reasoning(0)
                .cache(MessageV2.CacheTokens.builder().read(0).write(0).build())
                .build();
    }

    private double estimateCost(MessageV2.TokenUsage tokens, String modelId) {
        // 简单成本估算 — 后续可从 ProviderConfig 读取精确价格
        if (tokens == null) return 0.0;
        double inputPrice = 0.0;
        double outputPrice = 0.0;
        if (modelId != null && modelId.contains("glm")) {
            inputPrice = 0.001 / 1000;   // ¥0.001/1K tokens ≈ $0.00014/1K
            outputPrice = 0.001 / 1000;
        }
        return tokens.getInput() * inputPrice + tokens.getOutput() * outputPrice;
    }
}
```

- [ ] **Step 2: 验证编译通过**

```bash
cd /Users/admin/Documents/agentrt/agt2java && mvn compile -q 2>&1 | tail -5
```

Expected: BUILD SUCCESS

- [ ] **Step 3: Commit**

```bash
git add -A
git commit -m "$(cat <<'EOF'
feat: 重写 StreamDispatch 推送 chatmsg 兼容的 SSE 事件

- 移除所有 assistant.* 事件推送
- 改为推送 message.part.updated (step-start/text/tool/step-finish)
- 流结束时推送 message.updated (完整 Message Info 含 tokens/cost)
- 文本增量通过 delta 字段支持前端增量拼接
EOF
)"
```

---

### Task 6: 验证 Java 版编译和测试

**Files:**
- 无新建/修改文件，仅验证

- [ ] **Step 1: 完整编译**

```bash
cd /Users/admin/Documents/agentrt/agt2java && mvn compile 2>&1 | tail -10
```

Expected: BUILD SUCCESS，无编译错误

- [ ] **Step 2: 运行测试**

```bash
cd /Users/admin/Documents/agentrt/agt2java && mvn test 2>&1 | tail -20
```

- [ ] **Step 3: 检查 StreamDispatch 相关测试**

```bash
cd /Users/admin/Documents/agentrt/agt2java && mvn test -Dtest="*StreamDispatch*,*SessionProcessor*,*ProcessorContext*" 2>&1 | tail -20
```

- [ ] **Step 4: Commit（如有修复）**

```bash
git add -A
git commit -m "$(cat <<'EOF'
fix: 修复测试中因 StreamDispatch 重写导致的编译/运行失败
EOF
)"
```

---

### Task 7: 集成验证 — 启动 Java 服务并用 chrome-devtools 测试

**Files:**
- 无修改

- [ ] **Step 1: 启动 Java 服务**

```bash
cd /Users/admin/Documents/agentrt/agt2java && mvn spring-boot:run 2>&1 &
```

Expected: 服务在 5700 端口启动

- [ ] **Step 2: 验证健康检查**

```bash
curl -s http://localhost:5700/health | head -1
```

Expected: `{"status":"ok"...}`

- [ ] **Step 3: 创建测试 Session**

```bash
curl -s -X POST http://localhost:5700/session \
  -H "Content-Type: application/json" \
  -d '{"userId":"test","projectId":"demo","title":"sse-test"}' | python3 -m json.tool
```

记下返回的 session ID。

- [ ] **Step 4: 打开 SSE 事件流（另一个终端）**

```bash
curl -s -N http://localhost:5700/event?sessionID=<SESSION_ID>
```

- [ ] **Step 5: 发送测试消息**

```bash
curl -s -X POST "http://localhost:5700/session/<SESSION_ID>/prompt_stream" \
  -H "Content-Type: application/json" \
  -d '{"content":"hello, 请回复你好"}' &
```

- [ ] **Step 6: 验证 SSE 事件格式**

观察 SSE 事件流输出，确认：
- 事件 data 字段包含 `"type":"message.part.updated"` ✓
- Part type 为 `"step-start"`, `"text"`, `"step-finish"` ✓
- 文本增量有 `"delta"` 字段 ✓
- 流结束有 `"type":"message.updated"` 事件 ✓
- **不含** `assistant.` 前缀的事件名 ✓

- [ ] **Step 7: 测试工具调用消息**

```bash
curl -s -X POST "http://localhost:5700/session/<SESSION_ID>/prompt_stream" \
  -H "Content-Type: application/json" \
  -d '{"content":"读取 pom.xml 文件"}' &
```

观察 SSE 事件中是否包含 `"type":"tool"` 的 Part，状态是否为 `"running"` → `"completed"`。

- [ ] **Step 8: Commit（如有修复）**

```bash
git add -A
git commit -m "$(cat <<'EOF'
fix: 集成测试中发现的 SSE 事件格式修复
EOF
)"
```

---

## 完成标准

- [x] 死代码已删除（llmsdk/ + Transform*.java）
- [x] ToolState/ToolStatus Jackson 序列化与 TS SDK 一致
- [x] StreamDispatch 只推送 `message.part.updated` / `message.updated` 事件
- [x] SSE data 格式为 `{"type":"...","properties":{...}}`
- [x] 编译通过，现有测试不退化
- [x] 集成测试：chatmsg 能正常渲染流式文本和工具调用