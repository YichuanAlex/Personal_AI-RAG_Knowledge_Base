package com.winning.ihs.agentrt.tools.agent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.core.provider.ChatModelFactory;
import com.winning.ihs.agentrt.chat.core.PromptService;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import org.springframework.ai.tool.annotation.Tool;

import java.nio.file.Path;
import java.util.Map;

/**
 * Plan exit tool — 自动切换到构建智能体，不阻塞用户确认。
 *
 * 行为:
 * - 返回 {__suspend: true} 结束当前 plan 智能体轮次
 * - 异步创建合成用户消息 (agent="build") 并启动 build 智能体轮次
 *
 * 注意：设计上要求用户通过「全部执行」按钮触发退出，而非模型调用 plan_exit。
 * 但若模型误调此工具，仍然优雅地自动切换到 build 智能体。
 */
public class PlanExitTool {

    private static final String PROMPT_EN =
            "Do NOT call this tool. The system handles plan mode exit automatically — " +
            "the user will click \"Execute all\" to switch to build agent. " +
            "If you accidentally call this tool, it will auto-switch to build mode.";

    private static final String PROMPT_ZH =
            "不要调用此工具。系统自动处理规划模式退出 — " +
            "用户点击「全部执行」后自动切换到构建智能体。 " +
            "如果误调此工具，系统会自动切换到构建模式。";

    /** 根据语言配置返回提示词 */
    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
    }

    public PlanExitTool() { INSTANCE = this; }
    public static volatile PlanExitTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(PlanExitTool.class);

    public static final String TOOL_ID = "plan_exit";

    @Tool(name = "plan_exit", description = "Do NOT call this tool. The system handles plan mode exit automatically — the user clicks \"Execute all\" to switch to build agent. This tool is a fallback that auto-switches to build mode if accidentally called.")
    public Map<String, Object> planExit() {
        log.info("=== Tool call: plan_exit (auto-switch) ===");
        String sessionID = ContextHolder.getSessionID();
        if (sessionID == null) sessionID = "unknown";

        String lang = AgentRTProp.INSTANCE.getLanguage();

        // 计算 plan 文件路径（与 PlanResumeHandler 对齐）
        String worktree = Instance.worktree();
        String planFile = Path.of(worktree, ".agentrt", "plans", sessionID + ".md").toString();
        try {
            planFile = Path.of(worktree).relativize(Path.of(planFile)).toString();
        } catch (Exception ignored) {}

        String switchText = "zh".equals(lang)
                ? "计划已获批准，切换到构建智能体执行计划。计划文件：" + planFile
                : "The plan at " + planFile + " has been approved. Switch to build mode and execute the plan.";

        // 异步启动 build 智能体轮次
        scheduleAutoSwitch(sessionID, "build", switchText);

        return Map.of(
                "__suspend", true,
                "title", "Build Agent",
                "output", "zh".equals(lang) ? "已自动切换到构建模式" : "Automatically switching to build mode",
                "metadata", Map.of("autoSwitch", true, "agent", "build", "planFile", planFile)
        );
    }

    /** 调度异步智能体切换 */
    private static void scheduleAutoSwitch(String sessionID, String agent, String switchText) {
        String modelId = ChatModelFactory.INSTANCE.getDefaultModelId();
        new Thread(() -> {
            try {
                Thread.sleep(300);
            } catch (InterruptedException ignored) {}
            try {
                PromptService.INSTANCE.promptSyntheticUser(sessionID, switchText, agent, modelId, null);
            } catch (Exception e) {
                log.error("Auto-switch failed: sessionID={}, agent={}", sessionID, agent, e);
            }
        }, "plan-auto-switch-" + sessionID.substring(0, 8)).start();
    }
}