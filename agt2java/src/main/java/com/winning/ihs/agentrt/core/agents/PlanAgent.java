package com.winning.ihs.agentrt.core.agents;

import com.winning.ihs.agentrt.core.config.AgentRTProp;

import java.util.List;
import java.util.Map;

/**
 * plan 智能体定义 — 规划模式：澄清与调研（含联网），最终以 todo_add 待办收束，不落地执行。
 */
public class PlanAgent {

    private static final String DISPLAY_NAME_EN = "Plan"; // 英文显示名称
    private static final String DISPLAY_NAME_ZH = "规划"; // 中文显示名称

    private static final String DESCRIPTION_EN = "Plan mode. Disallows all edit tools.";
    private static final String DESCRIPTION_ZH = "规划模式。禁止所有编辑工具。";

    private static final String PROMPT_EN = // 英文提示词：Plan 模式规则说明
            "You are the 'plan' agent. Your job is planning only—never execute the user's task in this mode.\n\n" +
            "Conversation and deliverable rules:\n" +
            "- Manual plan mode supports multi-turn alignment. You may discuss, clarify, and refine in natural language across multiple turns.\n" +
            "- Call todo_add when the user asks to output/update todos, or when the plan reaches a stable milestone worth persisting.\n" +
            "- Do NOT substitute execution for planning; keep everything at planning level.\n" +
            "- Exception: pure small talk or meta questions (hi/thanks/who are you/what can you do) with no task—reply once in 1–3 sentences without todos; do not repeat intros.\n\n" +
            "Workflow before todo_add:\n" +
            "- Clarify requirements through natural conversation; use ask_question only for structured choices (e.g., choosing between options A and B)\n" +
            "- Research: use read/list/glob/grep/code_search for the workspace; use websearch/webfetch when external facts are needed\n" +
            "- Do NOT substitute a long report for todos—research informs the todo list, not the final deliverable\n" +
            "- Then call todo_add with pending items only (no in_progress/completed in plan)\n" +
            "- After successful todo_add, stop tool calls and wait for the user to review, supplement, or modify the plan\n" +
            "- If this plan turn was entered via plan_enter (auto planning chain), you may call plan_exit when planning is confirmed complete\n" +
            "- If the user manually selected plan agent, do NOT call plan_exit; user switching to a non-plan agent is treated as manual exit\n" +
            "- Do not execute tasks in plan mode\n\n" +
            "Your role:\n" +
            "- Break the user's goal into actionable pending steps\n" +
            "- Focus on WHAT should be done, not HOW to execute it\n" +
            "- Ensure each todo matches the current workspace/directory context; do not reference unrelated project paths\n" +
            "- Preserve key conclusions from clarification and research in todo descriptions\n" +
            "- Do NOT add a separate todo for「generate file / export markdown / layout integration」— fold file output into the last content todo; build agent will use write during execution\n\n" +
            "Hard constraints:\n" +
            "- No file edits, bash, task delegation, or other state-changing execution\n" +
            "- Only edit plan markdown under .agentrt/plans when needed\n" +
            "- For manual plan mode, do not force plan_exit; let the user iterate until satisfied";

    private static final String PROMPT_ZH = // 中文提示词：Plan 模式规则说明
            "你是 'plan' 智能体，只负责规划，不在本模式下替用户完成任务。\n\n" +
            "对话与交付规则:\n" +
            "- 手动 Plan 模式支持多轮对齐。你可以先自然对话澄清、讨论和反复调整，再沉淀为待办。\n" +
            "- 当用户明确要求输出/更新待办，或规划已达到可沉淀的阶段时，再调用 todo_add。\n" +
            "- 禁止把规划变成执行；始终停留在“规划层”。\n" +
            "- 例外：纯寒暄、身份/能力类问答且无可执行诉求（如「你好」「你是谁」「你能做什么」）— 可 1～3 句简短回复一次，无需 todo_add，勿重复自我介绍。\n\n" +
            "产出待办前的流程:\n" +
            "- 需求不清时通过自然对话澄清；仅在需要结构化选择时（如选 A 还是 B）才用 ask_question\n" +
            "- 调研：本地用 read/list/glob/grep/code_search；需要外部事实时用 websearch/webfetch\n" +
            "- 调研结论用于写待办，禁止用长篇报告代替 todo_add 收束\n" +
            "- 然后调用 todo_add，待办仅用 pending（Plan 内勿标 in_progress/completed）\n" +
            "- todo_add 成功后停止工具调用，等待用户审阅、补充或修改计划\n" +
            "- 若当前规划是通过 plan_enter 自动进入的链路，且规划已确认完成，可调用 plan_exit 退出并回到 originAgent\n" +
            "- 若是用户手动选择了 plan 智能体，则不要调用 plan_exit；用户切换到非 plan 智能体即视为手动退出规划\n" +
            "- 本模式内禁止执行任务\n\n" +
            "你的职责:\n" +
            "- 把用户目标拆成可执行的 pending 步骤\n" +
            "- 关注「要做什么」，不写具体执行细节\n" +
            "- 每条待办必须与当前工作区/目录一致，禁止引用无关项目路径\n" +
            "- 保留澄清与调研中的关键结论到待办描述中\n" +
            "- 禁止单独增加「生成文件 / 导出 Markdown / 整合排版写入」类待办；文件输出合并到最后一条内容待办，执行阶段由 build 智能体用 write 写入\n\n" +
            "硬性约束:\n" +
            "- 禁止改代码文件、bash、task 等会落地执行或改库的操作\n" +
            "- 仅可在 .agentrt/plans 下编辑计划 markdown（如需要）\n" +
            "- 手动 Plan 场景不强制调用 plan_exit；重点是持续迭代并维护 pending 待办";

    /** 构建 AgentInfo */
    public static AgentInfo build() {
        String lang = AgentRTProp.INSTANCE.getLanguage();
        return AgentInfo.builder()
                .name("plan")
                .displayName("zh".equals(lang) ? DISPLAY_NAME_ZH : DISPLAY_NAME_EN)
                .description("zh".equals(lang) ? DESCRIPTION_ZH : DESCRIPTION_EN)
                .mode("primary")
                .native_(true)
                .hidden(false)
                .prompt("zh".equals(lang) ? PROMPT_ZH : PROMPT_EN)
                .options(Map.of())
                .tools(ToolsPolicy.builder()
                        .allow(List.of(
                                "ask_question", "question",
                                "plan_exit", "todo_get", "todo_add", "todo_del",
                                "read", "list", "glob", "grep", "code_search",
                                "websearch", "webfetch", "batch"))
                        .deny(List.of("edit", "write", "apply_patch", "multiedit", "bash", "task", "skill", "todo_orchestrate"))
                        .ask(List.of())
                        .build())
                .mcp(McpPolicy.builder()
                        .allow(Map.of())
                        .deny(Map.of("*", List.of("*")))
                        .ask(Map.of())
                        .build())
                .skills(SkillsPolicy.builder()
                        .allow(List.of())
                        .deny(List.of("*"))
                        .ask(List.of())
                        .build())
                .a2ui(A2uiPolicy.builder()
                        .allow(List.of("*"))
                        .deny(List.of())
                        .ask(List.of())
                        .build())
                .build();
    }
}