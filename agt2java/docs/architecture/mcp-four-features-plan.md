# MCP 四大特性实现计划

> 日期：2026-05-29 · 状态：待实施

## 概述

四个待实现的 MCP 核心特性：

```
功能        类型       涉及文件
──────────  ────────  ──────────────────────────────────────────
mcp_search  新增       McpSearchTool（新）、ToolResolver（改）
熔断器      新增       McpCircuitBreaker（新）、McpToolCallback（改）
超时        改造       McpToolCallback（改）、McpSchemas（改）
循环护栏    新增       ToolGuardrail（新）、ToolInvoker（改）
```

---

## 阶段一：熔断器（1 天）

**优先级最高** — 纯新增类，零风险，改动集中在新增类 + 两处集成点。先做熔断器，阶段二超时改造 McpToolCallback.call() 时一并集成熔断器检查，减少合并冲突。

### 目标

对每个 MCP Server 维护独立熔断器。连续失败 N 次后自动熔断，之后的调用快速失败而不等待网络超时。冷却期后允许探测调用。

### 设计

参考 `L4CompactionCircuitBreaker.java` 的 CLOSED/OPEN/HALF_OPEN 模式。

```
状态转换：
  CLOSED ──连续失败 threshold 次──▶ OPEN
  OPEN ──冷却 cooldownMs 后──────▶ HALF_OPEN
  HALF_OPEN ──探测调用成功────────▶ CLOSED
  HALF_OPEN ──探测调用失败────────▶ OPEN
```

### 新增：McpCircuitBreaker.java

`core/mcpsdk/McpCircuitBreaker.java`：

```java
package com.winning.ihs.agentrt.core.mcpsdk;

import java.time.Instant;

public class McpCircuitBreaker {
    public enum State { CLOSED, OPEN, HALF_OPEN }

    private final String serverName;
    private final int threshold;       // 连续失败多少次后熔断（默认 3）
    private final long cooldownMs;     // 冷却时间（默认 60000ms）
    private State state = State.CLOSED;
    private int consecutiveFailures = 0;
    private Instant openedAt;

    public McpCircuitBreaker(String serverName, int threshold, long cooldownMs) {
        this.serverName = serverName;
        this.threshold = threshold;
        this.cooldownMs = cooldownMs;
    }

    public synchronized boolean allowCall() {
        switch (state) {
            case CLOSED: return true;
            case OPEN:
                if (Instant.now().isAfter(openedAt.plusMillis(cooldownMs))) {
                    state = State.HALF_OPEN;
                    return true;  // 允许一次探测
                }
                return false;     // 熔断中，快速失败
            case HALF_OPEN:
                return false;     // 已有探测在进行中
            default: return false;
        }
    }

    public synchronized void recordSuccess() {
        state = State.CLOSED;
        consecutiveFailures = 0;
        openedAt = null;
    }

    public synchronized void recordFailure() {
        consecutiveFailures++;
        if (state == State.HALF_OPEN) {
            state = State.OPEN;
            openedAt = Instant.now();
        } else if (state == State.CLOSED && consecutiveFailures >= threshold) {
            state = State.OPEN;
            openedAt = Instant.now();
        }
    }

    public State getState() { return state; }
    public int getConsecutiveFailures() { return consecutiveFailures; }

    public String getFailureMessage() {
        long remainingMs = openedAt != null
                ? cooldownMs - (Instant.now().toEpochMilli() - openedAt.toEpochMilli())
                : cooldownMs;
        return "MCP server " + serverName
                + " is temporarily unavailable (circuit breaker open, retry in "
                + Math.max(0, remainingMs / 1000) + "s)";
    }
}
```

### 集成点

**1. McpClientService.java** — 维护 per-server 熔断器

```java
// 新增字段
private final Map<String, McpCircuitBreaker> circuitBreakers = new ConcurrentHashMap<>();

public McpCircuitBreaker getCircuitBreaker(String serverName) {
    return circuitBreakers.computeIfAbsent(serverName, name -> {
        // 直接用 McpConfig，不经过 McpSchemas.McpServerConfig 中间类型
        McpConfig config = AgentRTProp.INSTANCE.getMcp() != null
                ? AgentRTProp.INSTANCE.getMcp().get(name) : null;
        int threshold = config != null && config.getCircuitBreaker() != null
                ? config.getCircuitBreaker().getThreshold() : 3;
        long cooldownMs = config != null && config.getCircuitBreaker() != null
                ? config.getCircuitBreaker().getCooldownMs() : 60_000;
        return new McpCircuitBreaker(name, threshold, cooldownMs);
    });
}
```

**2. McpToolCallback.java** — call() 入口检查熔断器

> **关键：allowCall() 只检查状态，不计数。recordFailure()/recordSuccess() 在工具执行后调用。** 避免在调用前递增计数导致双重计数。

```java
@Override
public String call(String toolInput) {
    // 熔断器检查
    McpCircuitBreaker breaker = McpClientService.INSTANCE.getCircuitBreaker(clientName);
    if (breaker != null && !breaker.allowCall()) {
        return breaker.getFailureMessage();
    }

    McpSyncClient activeClient = clients.get(clientName);
    if (activeClient == null) {
        breaker.recordFailure();
        return "Error calling MCP tool " + runtimeToolName + ": client not connected";
    }
    try {
        // ... 超时包裹 + 调用 ...
        String result = /* 正常返回 */;
        breaker.recordSuccess();  // 成功
        return result;
    } catch (Exception e) {
        breaker.recordFailure();  // 失败
        // ... 错误处理 ...
    }
}
```

### 与 mcp_search 协同

当 server 处于 OPEN 熔断状态时，mcp_search 应过滤掉该 server 的工具，避免 LLM 搜索到后被熔断器拦截。在 McpSearchTool.getCandidates() 中检查：

```java
// McpSearchTool.getCandidates() 中过滤熔断 server
private List<McpSchemas.McpToolInfo> getCandidates(String server) {
    List<McpSchemas.McpToolInfo> all = McpClientService.INSTANCE.getToolInfoList();
    return all.stream()
            .filter(t -> {
                McpCircuitBreaker breaker = McpClientService.INSTANCE
                        .getCircuitBreaker(t.clientName());
                return breaker == null || breaker.getState() != McpCircuitBreaker.State.OPEN;
            })
            // ... server 过滤 ...
            .toList();
}
```

### 配置

```yaml
mcp:
  my-server:
    circuit-breaker:
      threshold: 3        # 连续失败次数阈值
      cooldownMs: 60000   # 冷却时间（毫秒）
```

---


## 阶段二：超时保护（1 天）

**优先级高** — 改动最小、风险低、收益明显。与阶段一共享 McpToolCallback.call() 改造，一起做减少合并冲突。

### 目标

McpToolCallback.call() 对 MCP 工具调用增加 CompletableFuture 超时包裹，防止网络挂起导致调用线程无限阻塞。

### 当前代码

`McpToolCallback.java:80-82`：
```java
McpSchema.CallToolResult result = activeClient.callTool(
        new McpSchema.CallToolRequest(tool.name(), arguments)
);
```

`McpSchemas.java:53` 已有 `timeout` 字段（默认 30000ms），但仅用于连接建立，未用于工具调用。

### 改动点

**1. McpSchemas.java** — 扩展 McpServerConfig，新增 `toolTimeoutMs` 字段

```java
// 新增字段（独立于连接超时）
private int toolTimeoutMs = 30000;  // 工具调用超时（毫秒）
// getter/setter
public int getToolTimeoutMs() { return toolTimeoutMs; }
public void setToolTimeoutMs(int toolTimeoutMs) { this.toolTimeoutMs = toolTimeoutMs; }
```

**2. McpToolCallback.java** — call() 方法改造

> **修正点（对比原方案）**：
> - 用专用 `MCP_CALL_EXECUTOR` 线程池替代 `CompletableFuture.supplyAsync()` 默认的 ForkJoinPool common pool，避免多调用并发超时时耗尽公共池
> - 超时后 `future.cancel(true)` 尝试中断底层线程
> - 超时**不触发 onDisconnect**（超时≠断连，可能只是工具执行慢），仅连接级错误才触发重连
> - `getServerTimeoutMs()` 直接用 `McpConfig`，不经过 `McpSchemas.McpServerConfig` 中间类型

```java
// 专用线程池（类级静态字段）
private static final ExecutorService MCP_CALL_EXECUTOR =
    Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "mcp-tool-call");
        t.setDaemon(true);
        return t;
    });

@Override
public String call(String toolInput) {
    McpSyncClient activeClient = clients.get(clientName);
    if (activeClient == null) {
        return "Error calling MCP tool " + runtimeToolName + ": client not connected";
    }
    try {
        Map<String, Object> arguments = parseToolInput(toolInput);
        int timeoutMs = getServerTimeoutMs();
        McpSchema.CallToolResult result;
        if (timeoutMs > 0) {
            // 用专用线程池 + Future.get(timeout)，超时后可 cancel
            Future<McpSchema.CallToolResult> future = MCP_CALL_EXECUTOR.submit(() ->
                activeClient.callTool(
                    new McpSchema.CallToolRequest(tool.name(), arguments)));
            try {
                result = future.get(timeoutMs, TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                future.cancel(true);  // 尝试中断底层线程
                throw new McpTimeoutException(clientName, tool.name(), timeoutMs);
            }
        } else {
            result = activeClient.callTool(
                    new McpSchema.CallToolRequest(tool.name(), arguments));
        }
        // 提取文本内容（现有逻辑不变）
        StringBuilder sb = new StringBuilder();
        if (result.content() != null) {
            for (McpSchema.Content content : result.content()) {
                if (content instanceof McpSchema.TextContent text) {
                    sb.append(text.text());
                }
            }
        }
        return sb.toString();
    } catch (McpTimeoutException e) {
        // 超时不触发 onDisconnect，仅记录警告
        log.warn("MCP tool {} timed out on server {} after {}ms",
                tool.name(), clientName, e.getTimeoutMs());
        return "MCP tool call timed out after " + e.getTimeoutMs() + "ms: "
                + "server=" + clientName + ", tool=" + tool.name();
    } catch (Exception e) {
        // 连接级错误才触发重连
        onDisconnect.accept(clientName, e);
        return "Error calling MCP tool " + runtimeToolName + ": " + e.getMessage();
    }
}

private int getServerTimeoutMs() {
    // 直接用 McpConfig，不经过 McpSchemas.McpServerConfig 中间类型
    McpConfig config = AgentRTProp.INSTANCE.getMcp() != null
            ? AgentRTProp.INSTANCE.getMcp().get(clientName) : null;
    return config != null ? config.getToolTimeoutMs() : 30000;
}
```

**3. 新增 McpTimeoutException** — `core/mcpsdk/`

```java
package com.winning.ihs.agentrt.core.mcpsdk;

public class McpTimeoutException extends RuntimeException {
    private final String serverName;
    private final String toolName;
    private final int timeoutMs;

    public McpTimeoutException(String serverName, String toolName, int timeoutMs) {
        super("MCP tool call timed out: server=" + serverName
                + ", tool=" + toolName + ", timeout=" + timeoutMs + "ms");
        this.serverName = serverName;
        this.toolName = toolName;
        this.timeoutMs = timeoutMs;
    }
    // getters
    public String getServerName() { return serverName; }
    public String getToolName() { return toolName; }
    public int getTimeoutMs() { return timeoutMs; }
}
```

### 配置

```yaml
mcp:
  my-server:
    toolTimeoutMs: 30000   # 工具调用超时，默认 30s
    timeout: 10000         # 连接超时（已有）
```

---


## 阶段三：mcp_search（2-3 天）

**工作量大** — 新增 McpSearchTool + ToolIndex + SystemPrompt 改造 + ToolResolver 改造。

### 目标

当 MCP 工具数 >= 阈值（默认 30）时，仅注入 server 概要到 System Prompt，同时注入 mcp_search 工具。LLM 通过 mcp_search 按需发现工具。

### 整体流程

```
工具数 < 30:  全量注入所有 MCP 工具描述（当前行为，无变化）
工具数 >= 30: 仅注入 server 概要 + mcp_search 工具
              LLM 调用 mcp_search(query="xxx") → 返回匹配工具列表
              LLM 选中工具名 → 直接调用
```

### 新增类

**1. McpSearchTool.java** — `tools/mcp/McpSearchTool.java`

```java
package com.winning.ihs.agentrt.tools.mcp;

import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpSchemas;
import org.springframework.ai.tool.annotation.Tool;

import java.util.*;

public class McpSearchTool {

    @Tool(name = "mcp_search", description = """
            Search MCP tools by natural language query when you are unsure \
            which tool to use. Returns matching tool names, descriptions, \
            and their server. Use the returned tool name to call it directly.\
            """)
    public Map<String, Object> mcpSearch(
            @Tool(description = "Natural language description of what you want to do")
            String query,
            @Tool(description = "Filter by MCP server name (optional)")
            String server,
            @Tool(description = "Maximum results to return (default 10, max 30)")
            Integer topK) {

        int k = topK != null ? Math.min(topK, 30) : 10;
        List<McpSchemas.McpToolInfo> candidates = getCandidates(server);
        List<SearchResult> scored = scoreAndSort(query, candidates);
        List<SearchResult> top = scored.subList(0, Math.min(k, scored.size()));

        if (top.isEmpty()) {
            return Map.of("code", 200, "results", List.of(),
                    "hint", "No matching MCP tools. Try a different query or specify a server name.");
        }
        return Map.of("code", 200, "results", top,
                "hint", "Call the tool name directly to use it.");
    }

    /** 获取候选工具列表（按 server 过滤，排除熔断中的 server） */
    private List<McpSchemas.McpToolInfo> getCandidates(String server) {
        List<McpSchemas.McpToolInfo> all = McpClientService.INSTANCE.getToolInfoList();
        return all.stream()
                // 过滤熔断中的 server（问题 8 修正）
                .filter(t -> {
                    McpCircuitBreaker breaker = McpClientService.INSTANCE
                            .getCircuitBreaker(t.clientName());
                    return breaker == null
                            || breaker.getState() != McpCircuitBreaker.State.OPEN;
                })
                .filter(t -> server == null || server.isBlank()
                        || t.clientName().equalsIgnoreCase(server))
                .toList();
    }

    /** 文本匹配评分 */
    private List<SearchResult> scoreAndSort(String query, List<McpSchemas.McpToolInfo> candidates) {
        String[] tokens = query.toLowerCase().split("\\s+");
        return candidates.stream()
                .map(tool -> {
                    double score = 0;
                    String name = tool.originalName().toLowerCase();
                    String desc = tool.description() != null
                            ? tool.description().toLowerCase() : "";
                    for (String token : tokens) {
                        if (name.contains(token)) score += 3.0;
                        if (desc.contains(token)) score += 2.0;
                    }
                    // 提取 inputSchema 摘要（required 字段 + 类型，问题 3 修正）
                    Map<String, Object> schemaSummary = extractSchemaSummary(tool);
                    return new SearchResult(tool.key(), tool.originalName(),
                            tool.clientName(), tool.description(),
                            schemaSummary, score);
                })
                .filter(r -> r.matchScore() > 0)
                .sorted((a, b) -> Double.compare(b.matchScore(), a.matchScore()))
                .toList();
    }

    /** 提取 inputSchema 摘要：required 字段名 + 类型，避免完整 schema 太大 */
    private Map<String, Object> extractSchemaSummary(McpSchemas.McpToolInfo tool) {
        if (tool.inputSchema() == null) return Map.of();
        Map<String, Object> schema = tool.inputSchema();
        Map<String, Object> summary = new LinkedHashMap<>();
        Object required = schema.get("required");
        if (required != null) summary.put("required", required);
        Object properties = schema.get("properties");
        if (properties instanceof Map<?, ?> props) {
            Map<String, String> paramTypes = new LinkedHashMap<>();
            props.forEach((k, v) -> {
                if (v instanceof Map<?, ?> propDef) {
                    paramTypes.put(k.toString(),
                            propDef.getOrDefault("type", "any").toString());
                }
            });
            summary.put("params", paramTypes);
        }
        return summary;
    }

    // 搜索结果必须包含 inputSchema（问题 3 修正），否则 LLM 不知道参数结构
    record SearchResult(String toolName, String originalName, String serverName,
                        String description, Map<String, Object> inputSchema,
                        double matchScore) {}
}
```

**2. McpToolIndex.java** — 倒排索引（可选，P0 用遍历搜索即可）

```java
// P0 阶段跳过，用 McpToolAggregator.getToolInfoList() 直接遍历
// 后续工具数 > 500 时再引入倒排索引优化
```

**3. McpServer概要生成** — `McpClientService.java` 新增方法

```java
/** 生成 server 概要文本（用于 System Prompt 注入） */
public String buildServerSummary() {
    StringBuilder sb = new StringBuilder("<mcp_servers>\n");
    for (McpClientInfo info : listClients()) {
        sb.append(String.format("%s (%s): %d tools — %s\n",
                info.getName(), info.getStatus(),
                info.getTools().size(), summarizeServer(info)));
    }
    sb.append("</mcp_servers>\n");
    sb.append("When you need MCP data, call mcp_search(query=\"your need\")"
            + " to find the right tool. Then call the returned tool name directly.");
    return sb.toString();
}
```

### 改动文件

**1. ToolResolver.java** — 增加阈值判断逻辑

> **问题 6 修正**：明确 mcp_search 的注入方式。McpSearchTool 和 McpStatusTool 一样，在 ToolRegistry 中注册为内置工具，已包含在 `builtinToolCallbacks` 中。阈值分支不需要手动添加 mcp_search，只需要**不添加具体 MCP 工具**即可。

```java
public static List<ToolCallback> resolveToolCallbacks(AgentInfo agent, PromptTemplate template,
                                                       List<ToolCallback> builtinToolCallbacks) {
    List<ToolCallback> callbacks = new ArrayList<>(builtinToolCallbacks);

    // enabledTools 过滤（现有逻辑不变）
    // ...

    // MCP 工具处理
    List<ToolCallback> mcpTools = McpClientService.INSTANCE.getToolCallbacks();
    if (mcpTools != null && !mcpTools.isEmpty()) {
        int threshold = AgentRTProp.INSTANCE.getMcpSearchThreshold(); // 默认 30
        if (mcpTools.size() < threshold) {
            // 全量注入（当前行为，兼容模式）
            callbacks.addAll(mcpTools);
        } else {
            // 搜索模式：不注入具体 MCP 工具，仅通过 mcp_search 按需发现
            // mcp_search 和 mcp_status 已在 builtinToolCallbacks 中（ToolRegistry 注册）
            // 具体 MCP 工具（如 tushare_daily）不加入 callbacks
            log.info("MCP search mode: {} tools >= threshold {}, "
                    + "using mcp_search for discovery", mcpTools.size(), threshold);
        }
    }

    // agent allow 过滤（现有逻辑不变）
    // ...
    return callbacks;
}
```

**2. SystemPromptBuilder.java** 或 tool 注入链 — 增加 server 概要注入

当工具数 >= threshold 时，在 System Prompt 中注入 `<mcp_servers>` 区段：

```
<mcp_servers>
mdt-clinical (connected): 5 tools — 临床数据查询（申请、患者、会诊等）
tushare (connected): 200+ tools — A股金融数据（日线、指标、财务等）
</mcp_servers>

When you need MCP data, call mcp_search(query="your need") to find the right tool.
Then call the returned tool name directly.
```

**3. 自适应注入**：当 LLM 通过 mcp_search 发现工具后，系统需要在后续轮次中动态注入该工具的完整 schema。这需要：

- 在 Context 中维护 "已发现的 MCP 工具集合"（`discoveredMcpTools` Set）
- LLM 调用 mcp_search 返回结果后，LLM 可能直接调用返回的工具名
- 如果工具名在 discoveredMcpTools 中 → 直接执行
- 如果工具名不在 discoveredMcpTools 中 → 需要先在下一轮 prompt 中注入该工具的 schema

**简化方案（P0）**：mcp_search 返回完整的 toolName + description，LLM 调用时携带完整工具名（如 `tushare_daily`），McpToolAggregator 已有该工具名的 ToolCallback，直接执行即可。关键是 LLM 必须知道参数 schema — 所以 mcp_search 返回结果应包含 inputSchema 概要（至少包含必填参数名）。

### 配置

```yaml
mcp:
  searchThreshold: 30  # MCP 工具数 >= 30 时启用搜索模式
```

---

## 阶段四：循环护栏（2 天）

**中等工作量** — 新增 ToolGuardrail + 集成到 ToolInvoker + 前端状态通知。

### 目标

检测 LLM 在同一轮对话中用相同工具+相同参数重复调用并持续失败的死循环模式。

### 设计

参考 hermes-agent 的实现：SHA256 签名 + 重复失败计数器。

```
ToolGuardrail 工作流程：

1. 每次工具调用前记录：SHA256(toolName + serializedArgs)
2. 相同签名连续失败次数：
   - 第 1-2 次 → 允许
   - 第 3 次   → 在工具返回中注入警告：
     "[WARNING] This is the 3rd attempt with the same input. "
     + "The tool keeps returning errors. Consider changing your approach."
   - 第 5 次   → 硬拦截，工具不调用，直接返回：
     "[HARD STOP] Tool {name} called 5 times with the same input and "
     + "continuing to fail. Move on or try a different approach."
```

### 新增：ToolGuardrail.java

`tools/base/ToolGuardrail.java`：

```java
package com.winning.ihs.agentrt.tools.base;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ToolGuardrail {
    // 问题 1 修正：用 sessionId（对话轮次）做 key，不是 callId
    // callId 每次工具调用都不同，导致计数器永远停在 1
    // sessionId 在同一轮对话内不变，同一工具+相同参数的多次调用能正确累计
    private final Map<String, GuardContext> contexts = new ConcurrentHashMap<>();
    private static final int WARN_AT = 3;
    private static final int HARD_STOP_AT = 5;

    public record GuardResult(boolean blocked, String warningOrError) {
        public static GuardResult ALLOW = new GuardResult(false, null);
        public static GuardResult blocked(String msg) { return new GuardResult(true, msg); }
        public static GuardResult warn(String msg) { return new GuardResult(false, msg); }
    }

    /** 检查是否允许本次调用。sessionId 用 "agentId:turnId" 格式 */
    public GuardResult check(String sessionId, String toolName, String argsJson) {
        String signature = sha256(toolName + "::" + (argsJson != null ? argsJson : ""));
        GuardContext ctx = contexts.computeIfAbsent(sessionId, k -> new GuardContext());
        int count = ctx.record(signature);

        if (count >= HARD_STOP_AT) {
            return GuardResult.blocked(
                    "[HARD STOP] Tool " + toolName + " called " + count
                    + " times with the same input and continuing to fail. "
                    + "Move on or try a different approach.");
        }
        if (count >= WARN_AT) {
            return GuardResult.warn(
                    "[WARNING] This is the " + count + "th attempt with the same input. "
                    + "The tool keeps returning errors. Consider changing your approach.");
        }
        return GuardResult.ALLOW;
    }

    /** 工具调用成功后重置该签名的计数 */
    public void recordSuccess(String sessionId, String toolName, String argsJson) {
        String sig = sha256(toolName + "::" + (argsJson != null ? argsJson : ""));
        GuardContext ctx = contexts.get(sessionId);
        if (ctx != null) ctx.reset(sig);
    }

    /** 清理上下文（对话轮次结束时调用） */
    public void clear(String sessionId) { contexts.remove(sessionId); }

    private static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (Exception e) { return input; }
    }

    static class GuardContext {
        private String lastSignature;
        private int consecutiveSameInputFailures = 0;

        synchronized int record(String signature) {
            if (signature.equals(lastSignature)) {
                consecutiveSameInputFailures++;
            } else {
                lastSignature = signature;
                consecutiveSameInputFailures = 1;
            }
            return consecutiveSameInputFailures;
        }

        synchronized void reset(String signature) {
            if (signature.equals(lastSignature)) {
                consecutiveSameInputFailures = 0;
            }
        }
    }
}
```

### 集成到 ToolInvoker.java

```java
// 在 invoke() 方法中，工具调用前：
public static String invoke(MessagePart toolPart, List<ToolCallback> callbacks,
                            ProcessorContext ctx) {
    // ...
    String callId = toolPart.getCallID();
    String sessionId = ctx.getSessionId();  // 问题 1 修正：用 sessionId，不是 callId
    String toolName = /* ... */;
    String argsJson = currentState != null && currentState.getRaw() != null
            ? currentState.getRaw() : toJsonString(normalizedInput);

    // 循环护栏检查（用 sessionId 做上下文键，同一轮对话内累计计数）
    ToolGuardrail.GuardResult guard = ToolGuardrail.INSTANCE.check(
            sessionId, toolName, argsJson);
    if (guard.blocked()) {
        // 硬拦截：工具不执行，返回警告
        String stopMsg = guard.warningOrError();
        ToolResultHandler.handleError(callId, stopMsg, ctx);  // callId 用于响应
        return stopMsg;
    }

    // 正常执行工具
    try {
        result = matchingCallback.call(safeArgsJson);
        // 成功 → 重置护栏
        ToolGuardrail.INSTANCE.recordSuccess(sessionId, toolName, argsJson);
    } catch (Exception e) {
        // 失败 → 护栏已记录（在 check 中计数）
        // 如果是警告级别，将警告追加到错误信息
        String errorMsg = "Error executing tool " + toolName + ": " + e.getMessage();
        if (guard.warningOrError() != null) {
            errorMsg = guard.warningOrError() + "\n" + errorMsg;
        }
        // ...
    }
}
```

### 新增：ToolGuardrail 在 ToolRegistry 中注册为全局单例

---

## 实施顺序与依赖

```
阶段一（熔断器）──▶ 阶段二（超时）
     │                   │
     │  阶段二在 McpToolCallback.call() 中集成熔断器检查
     │  共享同一方法改造，减少合并冲突
     └───────┬───────────┘
             ▼
    阶段三（mcp_search）
             │  独立于前两个阶段
             │  getCandidates() 需检查熔断器状态（问题 8）
             ▼
    阶段四（循环护栏）
             │  独立，可与其他阶段并行
             ▼
          全部完成
```

**可并行开发**：熔断器 + 超时（阶段一二）与 mcp_search（阶段三）可并行推进，因为改动文件交集很小。循环护栏（阶段四）与其他阶段也完全独立。

---

## 涉及文件总览

```
新增文件:
  agt2java/src/main/java/com/winning/ihs/agentrt/core/mcpsdk/
    ├── McpCircuitBreaker.java      ← 熔断器
    └── McpTimeoutException.java    ← 超时异常

  agt2java/src/main/java/com/winning/ihs/agentrt/tools/mcp/
    └── McpSearchTool.java          ← MCP 工具搜索

  agt2java/src/main/java/com/winning/ihs/agentrt/tools/base/
    └── ToolGuardrail.java          ← 循环护栏

改动文件:
  agt2java/src/main/java/com/winning/ihs/agentrt/core/mcpsdk/
    ├── McpToolCallback.java        ← 超时包裹 + 熔断器集成
    ├── McpSchemas.java             ← toolTimeoutMs 字段
    └── McpClientService.java       ← 熔断器维护 + server 概要

  agt2java/src/main/java/com/winning/ihs/agentrt/chat/core/
    └── ToolResolver.java           ← 阈值判断 + mcp_search 注入

  agt2java/src/main/java/com/winning/ihs/agentrt/chat/handler/
    └── ToolInvoker.java            ← 循环护栏集成

  agt2java/src/main/java/com/winning/ihs/agentrt/chat/core/
    └── SystemPromptBuilder.java    ← server 概要注入（或通过其他注入链）
```

---

## 测试要点

### 超时
- 模拟 MCP Server 不响应（sleep 60s），验证 30s 后超时返回错误而非无限阻塞
- 验证超时后断连回调触发

### 熔断器
- 连续 3 次调用失败 → 验证第 4 次快速返回 "circuit breaker open" 而非等待超时
- 冷却 60s 后 → 验证探测调用恢复
- HALF_OPEN 探测失败 → 验证回到 OPEN 状态

### mcp_search
- MCP 工具数 < 30 → 验证全量注入（兼容模式）
- MCP 工具数 >= 30 → 验证仅注入 server 概要 + mcp_search
- mcp_search("查询A股行情") → 验证返回 tushare 相关工具
- mcp_search("不存在的功能") → 验证返回空结果 + 提示

### 循环护栏
- 同一工具+参数执行 3 次且都返回 error → 验证第 4 次调用时注入 WARNING
- 同一工具+参数执行 5 次且都返回 error → 验证第 6 次直接 HARD STOP 不调用
- 执行成功一次 → 验证计数器重置

---

## 修正记录（2026-05-29 评审后）

```
#  严重度  问题                        修正
─  ──────  ──────────────────────────  ────────────────────────────────────────
1  严重    循环护栏上下文键错误         callId → sessionId（callId 每次调用不同，
                                       导致计数器永远停在 1）
2  严重    熔断器计数时机              明确 allowCall() 只检查不计数，
                                       recordFailure()/recordSuccess() 在执行后调用
3  严重    mcp_search 缺 inputSchema   SearchResult 新增 inputSchema 字段，
                                       LLM 才能构造正确参数
4  中等    超时触发 onDisconnect       超时≠断连，不触发重连回调，仅 log.warn
5  中等    CompletableFuture 线程池    supplyAsync() 默认 ForkJoinPool →
                                       专用 MCP_CALL_EXECUTOR + future.cancel(true)
6  小      ToolResolver 阈值分支      明确 mcp_search 已在 builtinToolCallbacks 中，
                                       else 分支只需不添加具体 MCP 工具
7  小      McpConfig 类型不匹配       getServerTimeoutMs() / getCircuitBreaker() 直接用
                                       McpConfig，不经过 McpSchemas.McpServerConfig
8  小      mcp_search 与熔断器协同    getCandidates() 过滤 OPEN 状态的 server，
                                       避免搜索到被熔断的工具

优先级调整：超时→熔断器→mcp_search→循环护栏
       改为：熔断器→超时→mcp_search→循环护栏
       理由：熔断器纯新增零风险，且超时改造需与熔断器集成到同一方法
```