package com.winning.ihs.agentrt.chat.resolve;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.tools.a2ui.A2uiCatalogResolver;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A2UI 系统提示 — mirrors TS session/prompt/sys/A2uiPrompt.ts.
 *
 * 在每轮 LLM 调用前注入：
 * - a2ui 通道单选规则
 * - 可用预置表单清单（基于 agent a2ui allow/deny 策略过滤）
 */
public final class A2uiPrompt {

    private A2uiPrompt() {}

    /** 通道单选 + 阻塞模式约束（对所有 agent 有效） */
    public static String channelRules() {
        return AgentRTProp.INSTANCE.isZh() ? channelRulesZh() : channelRulesEn();
    }

    private static String channelRulesZh() {
        return String.join("\n", List.of(
                "<a2ui-channel-rules>",
                "你有三个可产出表单或结构化展示的工具，按以下决策树选择：",
                "",
                "  表单是否在下方 catalog 中？",
                "    ├─ 是 → 看 catalog 中的 mode 标签：",
                "    │        ├─ (mode: display)  → 调用 `display_surface`（内联展示，不阻塞，调用后可继续生成）",
                "    │        ├─ (mode: blocking) → 调用 `await_surface`（自动渲染并阻塞，直到用户响应）",
                "    │        └─ 无 mode 标签      → 默认 blocking → 调用 `await_surface`",
                "    └─ 否 → 需要向用户收集结构化输入？",
                "             ├─ 是 → 使用 `ask_question`（AI 生成交互表单，阻塞直到用户回答，答案不入库）",
                "             └─ 否 → 直接输出纯文本/markdown",
                "",
                "**重要**：catalog 中的 `(mode: ...)` 标签是唯一权威，不要自行判断表单是否有按钮或是否需要等待。",
                "  - display 表单可以有操作按钮，由表单渲染器独立处理，Agent 无需等待。",
                "  - blocking 表单必须阻塞 Agent 直到用户响应，即使表单看起来很简单。",
                "  - 始终遵循 catalog mode 标签，不要凭复杂度自行改通道。",
                "",
                "工具语义：",
                "  - **await_surface**（预置 blocking 表单）：对 catalog 中 `(mode: blocking)` 或无 mode 的 formId 调用。工具同时渲染并阻塞。不要输出 ```a2ui-form 代码块。调用后停止生成。",
                "  - **display_surface**（预置 display 表单）：对 catalog 中 `(mode: display)` 的 formId 调用。内联展示且不阻塞，调用后可继续生成。不要同时输出 ```a2ui-form 代码块。",
                "  - **ask_question**（澄清/采集）：AI 生成表单收集用户输入，答案仅用于推理，不写入数据库。调用后停止生成。",
                "",
                "跨工具规则：",
                "1. **通道单选**：使用 `await_surface` 或 `display_surface` 时，不要同时输出 ```a2ui-form  fenced block。",
                "2. **每轮最多一个表单工具**：同一 assistant 回合不要调用两个表单工具。",
                "3. **blocking 后停止**：调用 `await_surface` 或 `ask_question` 后，在工具返回前不要继续生成。",
                "4. **display 后可继续**：调用 `display_surface` 后可以继续生成文本。",
                "5. **mode 权威**：catalog 标记 `(mode: display)` 必须用 `display_surface`；`(mode: blocking)` 必须用 `await_surface`。",
                "</a2ui-channel-rules>"
        ));
    }

    private static String channelRulesEn() {
        return String.join("\n", List.of(
                "<a2ui-channel-rules>",
                "You have THREE tools that produce forms or structured displays. Pick the correct one using this decision tree:",
                "",
                "  Is the form listed in the catalog below?",
                "    ├─ YES → What mode does the catalog tag say?",
                "    │        ├─ (mode: display)  → call `display_surface` (renders inline, does NOT block — you continue generating after the call)",
                "    │        ├─ (mode: blocking) → call `await_surface` (auto-renders + blocks until user responds)",
                "    │        └─ no mode tag      → default blocking → call `await_surface`",
                "    └─ NO  → Need structured input from the user?",
                "             ├─ YES → use `ask_question` (AI-generated interactive form, blocks until user answers, answers are NOT written to any DB)",
                "             └─ NO  → just output plain text/markdown",
                "",
                "**Important**: The `(mode: ...)` tag in the catalog is the authoritative answer. Do NOT override it based on your own judgment about whether the form has buttons or needs user interaction.",
                "  - A display form CAN have action buttons — user interactions are handled independently by the form renderer, the Agent does NOT need to wait.",
                "  - A blocking form MUST block the Agent until the user responds, even if the form looks simple.",
                "  - Always follow the catalog mode tag, never your own assessment of the form's complexity.",
                "",
                "Tool semantics:",
                "  - **await_surface** (preset blocking form): Call with `formId` from the catalog for forms marked `(mode: blocking)` or without a mode tag. The tool BOTH renders the form AND blocks until user responds. Do NOT output ```a2ui-form blocks — the tool handles rendering automatically. After calling this tool, STOP generating further text.",
                "  - **display_surface** (preset display form): Call with `formId` from the catalog for forms marked `(mode: display)`. The tool renders the form inline in the conversation text WITHOUT blocking — you MAY continue generating text after this tool returns. Display forms CAN have action buttons — the Agent does not need to wait for them. Do NOT also emit a ```a2ui-form block.",
                "  - **ask_question** (reasoning clarification / data collection): AI-generated interactive form for clarifying direction or collecting data from the user. Answers are NOT written to any database — they only inform your next reasoning step. After calling this tool, STOP generating further text.",
                "",
                "Cross-tool rules:",
                "1. **Channel single-pick**: When using `await_surface` or `display_surface` for preset forms, do NOT also emit a ```a2ui-form fenced block — the tools handle rendering automatically.",
                "2. **At most one form per turn**: Never use two form tools in the same assistant turn.",
                "3. **Stop after blocking tools**: After calling `await_surface` or `ask_question`, stop generating further text until the tool returns.",
                "4. **Continue after display tools**: After calling `display_surface`, you MAY continue generating text — the form appears inline and does not block.",
                "5. **Mode is authoritative**: The catalog mode tag is the definitive rule. A form marked `(mode: display)` MUST use `display_surface`, even if it has buttons. A form marked `(mode: blocking)` MUST use `await_surface`, even if it seems simple.",
                "</a2ui-channel-rules>"
        ));
    }

    /** 当前 agent 可见的预置表单语义目录；无可见模板时返回空字符串 */
    public static String formCatalog(AgentInfo agent) {
        if (agent == null) {
            return "";
        }
        List<String> formIds = A2uiCatalogResolver.listFormIdsForAgent(agent);
        if (formIds.isEmpty()) {
            return "";
        }

        Map<String, A2uiCatalogResolver.CatalogMeta> metaMap = new HashMap<>();
        for (A2uiCatalogResolver.CatalogMetaEntry entry : A2uiCatalogResolver.listCatalogMetaForAgent(agent)) {
            metaMap.put(entry.formId(), entry.meta());
        }

        List<String> blockingLines = new ArrayList<>();
        List<String> displayLines = new ArrayList<>();

        for (String formId : formIds) {
            A2uiCatalogResolver.CatalogMeta meta = metaMap.get(formId);
            String mode = meta != null ? meta.mode() : "blocking";
            List<String> block = new ArrayList<>();
            if (meta != null) {
                block.add("formId=\"" + formId + "\" surfaceId=\"" + meta.surfaceId() + "\" (mode: " + mode + ")");
                if (!meta.description().isBlank()) {
                    block.add("  适用：" + meta.description());
                }
                if (!meta.keywords().isEmpty()) {
                    block.add("  关键词：" + String.join("、", meta.keywords()));
                }
                if (meta.statusCode() != null && !meta.statusCode().isBlank()) {
                    block.add("  生命周期阶段：" + meta.stage() + "(" + meta.statusCode() + ")");
                } else if (!meta.stage().isBlank()) {
                    block.add("  生命周期阶段：" + meta.stage());
                }
            } else {
                block.add("formId=\"" + formId + "\" (mode: blocking)");
            }

            if ("display".equals(mode)) {
                displayLines.addAll(block);
            } else {
                blockingLines.addAll(block);
            }
        }

        List<String> lines = new ArrayList<>();
        boolean zh = AgentRTProp.INSTANCE.isZh();
        lines.add("<a2ui-form-catalog>");
        lines.add(zh ? "以下预置 A2UI 表单可用：" : "The following preset A2UI forms are available:");
        lines.add("");

        if (!blockingLines.isEmpty()) {
            lines.add(zh ? "=== 阻塞表单（使用 await_surface）===" : "=== Blocking forms (use await_surface) ===");
            lines.addAll(blockingLines);
            lines.add("");
        }
        if (!displayLines.isEmpty()) {
            lines.add(zh ? "=== 展示表单（使用 display_surface）===" : "=== Display forms (use display_surface) ===");
            lines.addAll(displayLines);
            lines.add("");
        }

        if (zh) {
            lines.add("阻塞表单用法：await_surface(surfaceId=\"<surfaceId>\", formId=\"<formId>\", data={ /* 可选 */ })");
            lines.add("  → 工具自动渲染并阻塞；调用后停止生成；不要输出 ```a2ui-form 代码块。");
            lines.add("");
            lines.add("展示表单用法：display_surface(surfaceId=\"<surfaceId>\", formId=\"<formId>\", data={ /* 可选 */ })");
            lines.add("  → 工具内联渲染且不阻塞；可继续生成文本；不要输出 ```a2ui-form 代码块。");
        } else {
            lines.add("Blocking form usage: call await_surface(surfaceId=\"<surfaceId>\", formId=\"<formId>\", data={ /* optional */ })");
            lines.add("  → tool auto-renders + blocks. STOP generating after calling. Do NOT emit ```a2ui-form blocks.");
            lines.add("");
            lines.add("Display form usage: call display_surface(surfaceId=\"<surfaceId>\", formId=\"<formId>\", data={ /* optional */ })");
            lines.add("  → tool auto-renders inline. You MAY continue generating text. Do NOT emit ```a2ui-form blocks.");
        }
        lines.add("</a2ui-form-catalog>");

        return String.join("\n", lines);
    }

    /** 返回所有 a2ui 相关 system 提示段（便于 LoopTurn 逐段注入） */
    public static List<String> instructions(AgentInfo agent) {
        List<String> out = new ArrayList<>();
        out.add(channelRules());
        String catalog = formCatalog(agent);
        if (catalog != null && !catalog.isBlank()) {
            out.add(catalog);
        }
        return out;
    }
}
