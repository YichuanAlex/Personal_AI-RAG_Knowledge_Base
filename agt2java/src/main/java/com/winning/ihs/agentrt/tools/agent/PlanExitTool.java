package com.winning.ihs.agentrt.tools.agent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.sess.content.PlanTransitionStore;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import org.springframework.ai.tool.annotation.Tool;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Plan exit tool — 退出规划模式并回切到 originAgent。
 *
 * 行为:
 * - 返回 {__suspend: true} 结束当前 plan 智能体轮次
 * - 通过 metadata 返回系统信号：回切目标智能体与一次性自动执行待办
 */
public class PlanExitTool {

    private static final String PROMPT_EN =
            "Call this tool when planning is complete and you are ready to leave plan mode.\n\n" +
            "Use it after todo_add has produced a pending plan and no further planning steps are needed.\n\n" +
            "This tool exits plan mode and returns control to the origin agent so execution can continue there.";

    private static final String PROMPT_ZH =
            "当规划完成并准备退出 Plan 模式时调用此工具。\n\n" +
            "应在 todo_add 已输出 pending 计划、且无需继续规划时调用。\n\n" +
            "该工具会退出 Plan 模式，并把控制权回切到进入 Plan 前的 originAgent 继续执行。";

    /** 根据语言配置返回提示词 */
    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
    }

    public PlanExitTool() { INSTANCE = this; }
    public static volatile PlanExitTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(PlanExitTool.class);

    public static final String TOOL_ID = "plan_exit";

    @Tool(name = "plan_exit", description = "Call this tool when planning is complete. It exits plan mode, switches back to the origin agent (the agent before plan_enter), and emits an auto-run signal so pending todos can continue execution outside plan mode.")
    public Map<String, Object> planExit() {
        log.info("=== Tool call: plan_exit ===");
        String sessionID = ContextHolder.getSessionID();
        if (sessionID == null) sessionID = "unknown";

        String lang = AgentRTProp.INSTANCE.getLanguage();
        String originAgent = PlanTransitionStore.consumeOriginAgent(sessionID);
        if (originAgent == null || originAgent.isBlank()) {
            originAgent = fallbackOriginAgent();
        }

        // 计算 plan 文件路径（与 PlanResumeHandler 对齐）
        String worktree = Instance.worktree();
        String planFile = Path.of(worktree, ".agentrt", "plans", sessionID + ".md").toString();
        try {
            planFile = Path.of(worktree).relativize(Path.of(planFile)).toString();
        } catch (Exception ignored) {}

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("autoSwitch", true);
        metadata.put("agent", originAgent);
        metadata.put("originAgent", originAgent);
        metadata.put("planFile", planFile);
        metadata.put("autoExecutePlanTodos", true);
        metadata.put("trigger", "plan_exit");

        return Map.of(
                "__suspend", true,
                "title", "zh".equals(lang) ? "退出规划模式" : "Exit Plan Mode",
                "output", "zh".equals(lang)
                        ? ("已退出规划模式，回切到 " + originAgent + " 并准备自动执行待办")
                        : ("Exited plan mode, switching back to " + originAgent + " and preparing auto execution"),
                "metadata", metadata
        );
    }

    private static String fallbackOriginAgent() {
        String defaultAgent = AgentRTProp.INSTANCE.getDefaultAgent();
        if (defaultAgent != null && !defaultAgent.isBlank() && !"plan".equalsIgnoreCase(defaultAgent.trim())) {
            return defaultAgent.trim();
        }
        return "build";
    }
}