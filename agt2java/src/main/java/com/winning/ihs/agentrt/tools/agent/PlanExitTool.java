package com.winning.ihs.agentrt.tools.agent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.sess.content.ExecutionIntent;
import com.winning.ihs.agentrt.sess.content.PlanTransitionStore;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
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
            "Call this tool only when the plan flow was entered via plan_enter and planning is complete.\n\n" +
            "Use it after todo_add has produced a pending plan and no further planning steps are needed.\n\n" +
            "If plan agent was selected manually by the user, do NOT call this tool; user switching to a non-plan agent is the manual exit.";

    private static final String PROMPT_ZH =
            "仅当本轮规划是通过 plan_enter 进入，且规划完成时，才调用此工具。\n\n" +
            "应在 todo_add 已输出 pending 计划、且无需继续规划时调用。\n\n" +
            "若是用户手动选择了 plan 智能体，不要调用此工具；用户切换到非 plan 智能体即视为手动退出规划。";

    /** 根据语言配置返回提示词 */
    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
    }

    public PlanExitTool() { INSTANCE = this; }
    public static volatile PlanExitTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(PlanExitTool.class);

    public static final String TOOL_ID = "plan_exit";

    @Tool(name = "plan_exit", description = "Call this tool only for plan_enter -> plan_exit auto-planning flows. It exits plan mode, switches back to the origin agent (the agent before plan_enter), and starts the backend orchestrator to execute pending todos. If user selected plan agent manually, do not call this tool.")
    public Map<String, Object> planExit() {
        log.info("=== Tool call: plan_exit ===");
        String sessionID = ContextHolder.getSessionID();
        if (sessionID == null) sessionID = "unknown";

        String lang = AgentRTProp.INSTANCE.getLanguage();
        String rememberedOriginAgent = PlanTransitionStore.consumeOriginAgent(sessionID);
        String normalizedOriginAgent = rememberedOriginAgent == null ? "" : rememberedOriginAgent.trim();
        boolean autoResumeEnabled = !normalizedOriginAgent.isBlank();
        String originAgent = autoResumeEnabled ? normalizedOriginAgent : null;

        String worktree = Instance.worktree();
        String planFile = Path.of(worktree, ".agentrt", "plans", sessionID + ".md").toString();
        try {
            planFile = Path.of(worktree).relativize(Path.of(planFile)).toString();
        } catch (Exception ignored) {}

        // 自动链：plan source → skill source（让编排器可自动执行）
        if (autoResumeEnabled) {
            SessionTodo.promotePlanTodosToSkill(sessionID);
        }

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("planFile", planFile);
        metadata.put("trigger", "plan_exit");
        if (autoResumeEnabled) {
            metadata.put("autoSwitch", true);
            metadata.put("agent", originAgent);
            metadata.put("originAgent", originAgent);
            metadata.put("autoExecutePlanTodos", true);
            metadata.put("requiresManualExecution", false);

            // 后端直接启动编排器（替代前端 planExitAutoRun）
            ExecutionIntent.Info intent = new ExecutionIntent.Info();
            intent.setSessionId(sessionID);
            intent.setAutoExecute(true);
            intent.setTrigger(ExecutionIntent.Trigger.PLAN_EXIT);
            intent.setScope(ExecutionIntent.Scope.ALL);
            intent.setAgent(originAgent);
            intent.setOriginAgent(originAgent);
            ExecutionIntent.put(intent);
            // 编排器在 prompt.complete 后由 OrchestratorAutoStart 启动
        } else {
            metadata.put("autoSwitch", false);
            metadata.put("autoExecutePlanTodos", false);
            metadata.put("requiresManualExecution", true);
        }

        String output = autoResumeEnabled
                ? ("zh".equals(lang)
                    ? ("已退出规划模式，回切到 " + originAgent + " 并准备自动执行待办")
                    : ("Exited plan mode, switching back to " + originAgent + " and preparing auto execution"))
                : ("zh".equals(lang)
                    ? "已退出规划模式。请手动切换到目标智能体并点击“开始执行”。"
                    : "Exited plan mode. Please switch to the target agent and click Start Execution.");

        return Map.of(
                "__suspend", true,
                "title", "zh".equals(lang) ? "退出规划模式" : "Exit Plan Mode",
                "output", output,
                "metadata", metadata
        );
    }
}