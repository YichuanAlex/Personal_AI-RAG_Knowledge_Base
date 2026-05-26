package com.winning.ihs.agentrt.tools.agent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.tools.base.ContextHolder;

import com.winning.ihs.agentrt.base.utils.Bus;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 待办写入工具 — 1:1 镜像 TS agent/tools/agent/TodoAddTool.ts。
 *
 * TS 版行为：
 * - 工具 ID: "todo_add"
 * - 参数: todos (结构化数组，不含 sessionId)
 * - 返回: title 为 "{N} todos"，output 为 JSON 序列化的 todo 列表
 * - metadata.todos 直接返回入参（非重新读取）
 * - pending 计数: status != "completed" 的项
 */
public class TodoAddTool {

    private static final String PROMPT_EN =
            "Use this tool to add or update items in a structured task list for your current coding session. " +
            "Helps track progress, organize complex tasks (3+ steps), and demonstrate thoroughness.\n\n" +
            "When to Use:\n" +
            "- Complex multistep tasks (3+ steps)\n" +
            "- Non-trivial tasks requiring planning\n" +
            "- User explicitly requests todo list\n" +
            "- After receiving new instructions\n" +
            "- After completing a task\n\n" +
            "When NOT to Use:\n" +
            "- Single straightforward task\n" +
            "- Trivial task\n" +
            "- Purely conversational/informational request\n\n" +
            "Task States: pending, in_progress, completed, cancelled\n" +
            "- Only ONE task in_progress at a time\n" +
            "- Mark tasks complete IMMEDIATELY after finishing\n" +
            "- Cancel tasks that become irrelevant";

    private static final String PROMPT_ZH =
            "使用此工具为当前编码会话添加或更新结构化的任务列表项。帮助跟踪进度、组织复杂任务（3步以上）并展示工作严谨性。\n\n" +
            "何时使用：\n" +
            "- 复杂的多步骤任务（3步以上）\n" +
            "- 需要规划的非简单任务\n" +
            "- 用户明确要求待办列表\n" +
            "- 收到新指令后\n" +
            "- 完成任务后\n\n" +
            "何时不要使用：\n" +
            "- 单一的简单任务\n" +
            "- 微不足道的任务\n" +
            "- 纯对话性/信息性请求\n\n" +
            "任务状态：pending、in_progress、completed、cancelled\n" +
            "- 同一时间只能有一个任务处于 in_progress 状态\n" +
            "- 批量执行期间：每次 todo_add 只推进一条（pending→in_progress 或 in_progress→completed）\n" +
            "- 完成任务后立即标记为已完成\n" +
            "- 取消变得不再相关的任务";

    /** 根据语言配置返回提示词 */
    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
    }

    public TodoAddTool() { INSTANCE = this; }
    public static volatile TodoAddTool INSTANCE;
    private static final Logger log =
            LoggerFactory.getLogger(TodoAddTool.class);
    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Tool(name = "todo_add",
            description = "Use this tool to add or update items in a structured task list for your current coding session. Helps track progress, organize complex tasks (3+ steps), and demonstrate thoroughness. Use proactively: after receiving new instructions, completing tasks, starting new tasks. Each item has: content (description), status (pending/in_progress/completed/cancelled), priority (high/medium/low). Skip for single straightforward tasks, trivial tasks, purely conversational/informational requests. Only ONE task in_progress at a time. Mark tasks complete IMMEDIATELY after finishing.")
    public Map<String, Object> todoAdd(
            @ToolParam(description = "Array of todo items. Each item is an object with: content (string, brief task description), status (string: pending/in_progress/completed/cancelled), priority (string: high/medium/low). Must be an array even for a single item.", required = true)
            Object todos) {
        String effectiveSessionId = ContextHolder.getSessionID();
        String agentName = ContextHolder.getAgentName();
        log.info("=== Tool call: todo_add === effectiveSessionId={}, todos type={}", effectiveSessionId, todos != null ? todos.getClass().getSimpleName() : "null");

        if (effectiveSessionId == null || effectiveSessionId.isBlank()) {
            return Map.of("error", "sessionId is required");
        }
        if (todos == null) {
            return Map.of("error", "todos is required");
        }
        try {
            List<SessionTodo.Info> parsed = parseTodos(todos);
            String planStatusError = validatePlanTodoStatuses(agentName, effectiveSessionId, parsed);
            if (planStatusError != null) {
                return Map.of("error", planStatusError);
            }
                        log.info("todo_add parsed {} todo items", parsed.size());
            if (parsed.isEmpty()) {
                return Map.of("error", "No valid todos provided");
            }

            // 标记来源：plan 智能体产出 → source=plan（需用户确认）；
            // 其他智能体（build/skill 等）产出 → source=skill（自动执行）
            String source = ("plan".equalsIgnoreCase(agentName)) ? "plan" : "skill";
            for (SessionTodo.Info info : parsed) {
                // 若 LLM 已传 source 则保留，否则自动推断
                if (info.getSource() == null || info.getSource().isBlank()) {
                    info.setSource(source);
                }
            }

            // 执行期间：将 LLM 传入的状态更新 merge 到已有完整列表，禁止全量替换或新增条目
            if (SessionTodo.isExecutingTodos(effectiveSessionId)) {
                List<SessionTodo.Info> existing = SessionTodo.currentTodos(effectiveSessionId);
                if (!existing.isEmpty()) {
                    MergeResult mergeResult = mergeExecutionTodoUpdates(existing, parsed);
                    if (mergeResult.executionError() != null) {
                        return Map.of("error", mergeResult.executionError());
                    }
                    if (mergeResult.rejectedCount() > 0 && mergeResult.appliedCount() == 0) {
                        return Map.of("error", "执行期间禁止新增待办。当前待办已被锁定，只能更新已有条目状态，不能新增。");
                    }
                    parsed = mergeResult.merged();
                }
            }

            // 逐条推进：对比旧列表与新列表的状态变化，逐条发布 SSE 事件
            List<SessionTodo.Info> currentList = SessionTodo.get(effectiveSessionId);
            emitProgressiveTodoUpdates(effectiveSessionId, currentList, parsed);

            SessionTodo.update(effectiveSessionId, parsed);

            // TS 基线: title 计数过滤掉 completed 状态
            long pending = parsed.stream().filter(t -> !"completed".equals(t.getStatus())).count();
            String json = objectMapper.writeValueAsString(parsed);

            // TS 基线: metadata.todos 直接返回入参（非重新读取）
            // sessionID 用于前端 todo_add 卡片判定 executingTodos 隐藏条件
            return Map.of(
                    "title", pending + " todos",
                    "output", json,
                    "metadata", Map.of("todos", parsed, "agent", agentName != null ? agentName : "", "sessionID", effectiveSessionId)
            );
        } catch (Exception e) {
            log.error("todo_add parse error: {}", e.getMessage());
            return Map.of("error", "Failed to parse todos: " + e.getMessage());
        }
    }

    private List<SessionTodo.Info> parseTodos(Object todosInput) throws Exception {
        List<SessionTodo.Info> result = new ArrayList<>();
        Object node = todosInput instanceof String
                ? objectMapper.readValue((String) todosInput, Object.class)
                : todosInput;

        // LLM 可能传单个对象而非数组 — 自动包装成数组
        if (node instanceof Map<?, ?>) {
            node = List.of(node);
        }

        if (node instanceof List<?>) {
            for (Object item : (List<?>) node) {
                if (!(item instanceof Map<?, ?>)) continue;
                result.add(parseTodoItem((Map<?, ?>) item));
            }
        }
        return result;
    }

    private SessionTodo.Info parseTodoItem(Map<?, ?> map) {
        SessionTodo.Info info = new SessionTodo.Info();
        info.setContent(map.containsKey("content") ? String.valueOf(map.get("content")) : "");
        info.setStatus(map.containsKey("status") ? String.valueOf(map.get("status")) : "pending");
        info.setPriority(map.containsKey("priority") ? String.valueOf(map.get("priority")) : "medium");
        return info;
    }

    private boolean isPlanTurn(String agentName, String sessionId) {
        return "plan".equalsIgnoreCase(agentName);
    }

    private String validatePlanTodoStatuses(String agentName, String sessionId, List<SessionTodo.Info> parsed) {
        if (!isPlanTurn(agentName, sessionId) || parsed == null || parsed.isEmpty()) {
            return null;
        }
        for (SessionTodo.Info item : parsed) {
            if (item == null) {
                continue;
            }
            String status = item.getStatus() != null ? item.getStatus().trim().toLowerCase() : "pending";
            if ("in_progress".equals(status) || "completed".equals(status) || "complete".equals(status) || "done".equals(status)) {
                return "Plan 模式下 todo_add 仅允许 pending/cancelled 状态；执行进度请由用户在非 plan 智能体下触发「全部执行」后更新。";
            }
        }
        return null;
    }

    private record MergeResult(List<SessionTodo.Info> merged, int appliedCount, int rejectedCount,
                               String executionError) {}

    /**
     * 执行期间 merge：保留 Plan 完整 content，仅更新 status/priority。
     * LLM 常传缩写 title，需前缀/顺序对齐而非精确匹配。
     * 每次 todo_add 只允许单步推进（pending→in_progress 或 in_progress→completed）。
     */
    private MergeResult mergeExecutionTodoUpdates(List<SessionTodo.Info> existing,
                                                  List<SessionTodo.Info> incoming) {
        List<SessionTodo.Info> merged = new ArrayList<>();
        for (SessionTodo.Info ex : existing) {
            SessionTodo.Info copy = new SessionTodo.Info(ex.getContent());
            copy.setStatus(ex.getStatus());
            copy.setPriority(ex.getPriority());
            copy.setSource(ex.getSource());
            merged.add(copy);
        }

        int appliedCount = 0;
        int rejectedCount = 0;
        for (int i = 0; i < incoming.size(); i++) {
            SessionTodo.Info item = incoming.get(i);
            int idx = findMatchingTodoIndex(merged, item, i);
            if (idx < 0) {
                rejectedCount++;
                log.info("todo_add rejected new item during execution: content={}",
                        item.getContent());
                continue;
            }
            appliedCount++;
            String status = item.getStatus();
            if (status != null && !status.isBlank()) {
                merged.get(idx).setStatus(status);
            }
            String priority = item.getPriority();
            if (priority != null && !priority.isBlank()) {
                merged.get(idx).setPriority(priority);
            }
        }
        if (rejectedCount > 0) {
            log.info("todo_add execution merge: applied={}, rejected={}, kept {} items",
                    appliedCount, rejectedCount, merged.size());
        }
        return clampSingleExecutionStep(existing, merged, appliedCount, rejectedCount);
    }

    /**
     * 执行期间强制逐条推进：单次 todo_add 最多接受一条合法状态变更。
     * LLM 常一次传入 7～8 条 completed；此处只保留一条合法变更，其余丢弃。
     */
    private MergeResult clampSingleExecutionStep(List<SessionTodo.Info> existing,
                                                 List<SessionTodo.Info> merged,
                                                 int appliedCount,
                                                 int rejectedCount) {
        List<Integer> changed = findStatusChangedIndices(existing, merged);
        if (changed.isEmpty()) {
            return new MergeResult(merged, appliedCount, rejectedCount, null);
        }
        if (changed.size() == 1) {
            int idx = changed.get(0);
            if (!isAllowedExecutionTransition(existing.get(idx).getStatus(), merged.get(idx).getStatus())) {
                return new MergeResult(copyExistingList(existing), 0, rejectedCount + 1,
                        "执行期间每次 todo_add 只能单步推进：pending→in_progress 或 in_progress→completed。"
                                + "不能从 pending 直接跳到 completed，也不要一次改多条。");
            }
            // 顺序校验：将某条标为 in_progress 时，其前面所有待办必须已完成（禁止跳步）
            String newStatus = normalizeStatus(merged.get(idx).getStatus());
            if ("in_progress".equals(newStatus) && !allPriorCompleted(existing, idx)) {
                int firstIncomplete = firstIncompleteIndexBefore(existing, idx);
                return new MergeResult(copyExistingList(existing), 0, rejectedCount + 1,
                        "顺序执行校验失败：第 " + (firstIncomplete + 1) + " 条待办尚未完成，"
                                + "不能跳到第 " + (idx + 1) + " 条。必须按顺序逐条完成。");
            }
            return new MergeResult(merged, 1, rejectedCount, null);
        }

        Integer keepIdx = selectSingleAllowedChange(existing, merged, changed);
        if (keepIdx == null) {
            return new MergeResult(copyExistingList(existing), 0, rejectedCount + changed.size(),
                    "执行期间每次 todo_add 只能更新一条待办状态（pending→in_progress 或 in_progress→completed）。"
                            + "请逐条推进，不要一次标记多项 completed。");
        }
        // 顺序校验（同上单条逻辑）
        String newStatus = normalizeStatus(merged.get(keepIdx).getStatus());
        if ("in_progress".equals(newStatus) && !allPriorCompleted(existing, keepIdx)) {
            int firstIncomplete = firstIncompleteIndexBefore(existing, keepIdx);
            return new MergeResult(copyExistingList(existing), 0, rejectedCount + changed.size(),
                    "顺序执行校验失败：第 " + (firstIncomplete + 1) + " 条待办尚未完成，"
                            + "不能跳到第 " + (keepIdx + 1) + " 条。必须按顺序逐条完成。");
        }

        List<SessionTodo.Info> clamped = copyExistingList(existing);
        clamped.get(keepIdx).setStatus(merged.get(keepIdx).getStatus());
        String priority = merged.get(keepIdx).getPriority();
        if (priority != null && !priority.isBlank()) {
            clamped.get(keepIdx).setPriority(priority);
        }
        log.warn("todo_add execution: clamped {} simultaneous status changes to single update at index {}",
                changed.size(), keepIdx);
        return new MergeResult(clamped, 1, rejectedCount + changed.size() - 1, null);
    }

    private static List<Integer> findStatusChangedIndices(List<SessionTodo.Info> existing,
                                                          List<SessionTodo.Info> merged) {
        List<Integer> changed = new ArrayList<>();
        int max = Math.min(existing.size(), merged.size());
        for (int i = 0; i < max; i++) {
            if (!normalizeStatus(existing.get(i).getStatus())
                    .equals(normalizeStatus(merged.get(i).getStatus()))) {
                changed.add(i);
            }
        }
        return changed;
    }

    private static Integer selectSingleAllowedChange(List<SessionTodo.Info> existing,
                                                     List<SessionTodo.Info> merged,
                                                     List<Integer> changed) {
        for (int i : changed) {
            if (isAllowedExecutionTransition(existing.get(i).getStatus(), merged.get(i).getStatus())
                    && "completed".equals(normalizeStatus(merged.get(i).getStatus()))) {
                return i;
            }
        }
        changed.sort(Integer::compareTo);
        for (int i : changed) {
            if (isAllowedExecutionTransition(existing.get(i).getStatus(), merged.get(i).getStatus())
                    && "in_progress".equals(normalizeStatus(merged.get(i).getStatus()))) {
                return i;
            }
        }
        return null;
    }

    private static boolean isAllowedExecutionTransition(String oldStatus, String newStatus) {
        String oldS = normalizeStatus(oldStatus);
        String newS = normalizeStatus(newStatus);
        if (oldS.equals(newS)) {
            return false;
        }
        if ("pending".equals(oldS) && "in_progress".equals(newS)) {
            return true;
        }
        if ("in_progress".equals(oldS) && "completed".equals(newS)) {
            return true;
        }
        if ("pending".equals(oldS) && "cancelled".equals(newS)) {
            return true;
        }
        return "in_progress".equals(oldS) && "cancelled".equals(newS);
    }

    private static String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            return "pending";
        }
        String s = status.trim().toLowerCase();
        if ("complete".equals(s) || "done".equals(s)) {
            return "completed";
        }
        return s;
    }

    /** 检查 index 之前的所有待办是否都已完成（顺序校验） */
    private static boolean allPriorCompleted(List<SessionTodo.Info> todos, int index) {
        for (int i = 0; i < index; i++) {
            if (!"completed".equals(normalizeStatus(todos.get(i).getStatus()))) {
                return false;
            }
        }
        return true;
    }

    /** 找到 index 之前第一条未完成的待办索引（用于错误提示） */
    private static int firstIncompleteIndexBefore(List<SessionTodo.Info> todos, int index) {
        for (int i = 0; i < index; i++) {
            if (!"completed".equals(normalizeStatus(todos.get(i).getStatus()))) {
                return i;
            }
        }
        return -1;
    }

    private static List<SessionTodo.Info> copyExistingList(List<SessionTodo.Info> existing) {
        List<SessionTodo.Info> copy = new ArrayList<>();
        for (SessionTodo.Info ex : existing) {
            SessionTodo.Info item = new SessionTodo.Info(ex.getContent());
            item.setStatus(ex.getStatus());
            item.setPriority(ex.getPriority());
            item.setSource(ex.getSource());
            copy.add(item);
        }
        return copy;
    }

    private static int findMatchingTodoIndex(List<SessionTodo.Info> existing,
                                             SessionTodo.Info incoming,
                                             int incomingIndex) {
        String content = normalizeContent(incoming.getContent());
        if (content.isEmpty()) {
            return -1;
        }

        // 优先按当前位置对齐，避免多个相同前缀时误匹配到前一项
        if (incomingIndex >= 0 && incomingIndex < existing.size()) {
            String existingAtIndex = normalizeContent(existing.get(incomingIndex).getContent());
            if (content.equals(existingAtIndex)) {
                return incomingIndex;
            }
        }

        for (int i = 0; i < existing.size(); i++) {
            if (content.equals(normalizeContent(existing.get(i).getContent()))) {
                return i;
            }
        }

        if (incomingIndex >= 0 && incomingIndex < existing.size()) {
            String existingAtIndex = normalizeContent(existing.get(incomingIndex).getContent());
            if (existingAtIndex.startsWith(content) || content.startsWith(existingAtIndex)) {
                return incomingIndex;
            }
        }

        for (int i = 0; i < existing.size(); i++) {
            String existingContent = normalizeContent(existing.get(i).getContent());
            if (existingContent.startsWith(content) || content.startsWith(existingContent)) {
                return i;
            }
        }

        return -1;
    }

    private static String normalizeContent(String content) {
        return content != null ? content.trim() : "";
    }

    /**
     * 逐条推进：对比旧列表与新列表的状态变化，逐条发布 Bus 事件（→ SSE → Dock 实时刷新）。
     * 每条状态变更间隔 200ms，让 Dock 逐格推进而非一把全更新。
     */
    private void emitProgressiveTodoUpdates(String sessionID,
                                             List<SessionTodo.Info> oldList,
                                             List<SessionTodo.Info> newList) {
        if (oldList == null || oldList.isEmpty()) return;

        // 找出状态变更的条目索引
        List<Integer> changedIndices = new ArrayList<>();
        int maxCompare = Math.min(oldList.size(), newList.size());
        for (int i = 0; i < maxCompare; i++) {
            String oldStatus = oldList.get(i).getStatus() != null ? oldList.get(i).getStatus() : "pending";
            String newStatus = newList.get(i).getStatus() != null ? newList.get(i).getStatus() : "pending";
            if (!oldStatus.equals(newStatus)) {
                changedIndices.add(i);
            }
        }

        if (changedIndices.isEmpty()) {
            log.info("emitProgressiveTodoUpdates: no status changes found, skip progressive SSE");
            return;
        }

        log.info("emitProgressiveTodoUpdates: found {} status changes for session {}, indices={}",
                changedIndices.size(), sessionID, changedIndices);

        // 从旧列表构建渐进式中间状态列表
        List<SessionTodo.Info> progressive = new ArrayList<>();
        for (SessionTodo.Info info : oldList) {
            SessionTodo.Info copy = new SessionTodo.Info(info.getContent());
            copy.setStatus(info.getStatus());
            copy.setPriority(info.getPriority());
            copy.setSource(info.getSource());
            progressive.add(copy);
        }
        // 补充新增条目（新列表比旧列表长）
        if (newList.size() > progressive.size()) {
            for (int i = progressive.size(); i < newList.size(); i++) {
                SessionTodo.Info copy = new SessionTodo.Info(newList.get(i).getContent());
                copy.setStatus(newList.get(i).getStatus());
                copy.setPriority(newList.get(i).getPriority());
                copy.setSource(newList.get(i).getSource());
                progressive.add(copy);
            }
        }

        // 逐条应用状态变更并发布 Bus 事件
        for (int idx : changedIndices) {
            progressive.get(idx).setStatus(newList.get(idx).getStatus());
            Bus.publish(SessionTodo.EventUpdated, SessionTodo.UpdatedPayload.builder()
                    .sessionID(sessionID)
                    .todos(new ArrayList<>(progressive))
                    .build());
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }
}