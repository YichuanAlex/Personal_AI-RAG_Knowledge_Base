package com.winning.ihs.agentrt.chat.resolve;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.tools.interact.A2uiCatalogResolver;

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
        lines.add("<a2ui-form-catalog>");
        lines.add("The following preset A2UI forms are available:");
        lines.add("");

        if (!blockingLines.isEmpty()) {
            lines.add("=== Blocking forms (use await_surface) ===");
            lines.addAll(blockingLines);
            lines.add("");
        }
        if (!displayLines.isEmpty()) {
            lines.add("=== Display forms (use display_surface) ===");
            lines.addAll(displayLines);
            lines.add("");
        }

        lines.add("Blocking form usage: call await_surface(surfaceId=\"<surfaceId>\", formId=\"<formId>\", data={ /* optional */ })");
        lines.add("  → tool auto-renders + blocks. STOP generating after calling. Do NOT emit ```a2ui-form blocks.");
        lines.add("");
        lines.add("Display form usage: call display_surface(surfaceId=\"<surfaceId>\", formId=\"<formId>\", data={ /* optional */ })");
        lines.add("  → tool auto-renders inline. You MAY continue generating text. Do NOT emit ```a2ui-form blocks.");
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
