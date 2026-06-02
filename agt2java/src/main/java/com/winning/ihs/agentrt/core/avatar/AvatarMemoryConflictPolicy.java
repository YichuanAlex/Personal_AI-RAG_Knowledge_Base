package com.winning.ihs.agentrt.core.avatar;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpaceSpaceRef;
import com.winning.ihs.agentrt.core.memory.ConfidenceCalculator;
import com.winning.ihs.agentrt.core.memory.MemorySource;
import com.winning.ihs.agentrt.core.memory.MemoryType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 数字分身：.agent 四文件（身份段）与 USER_IDENTITY / USER_PREFERENCE 记忆的冲突策略。
 */
public final class AvatarMemoryConflictPolicy {

    private static final int MIN_DUPLICATE_CHARS = 4;
    /** PASSIVE 记忆衰减后置信度低于此值且与基线重复时，不注入 preload */
    private static final double PASSIVE_PRELOAD_MIN_CONFIDENCE = 0.85;

    private AvatarMemoryConflictPolicy() {}

    public static boolean isZh() {
        return "zh".equalsIgnoreCase(AgentRTProp.INSTANCE.getLanguage());
    }

    /** 注入系统提示词 {@code <conflict-policy>} */
    public static String promptBlock() {
        if (isZh()) {
            return String.join("\n",
                    "<conflict-policy>",
                    "数字分身运行时存在两层人设来源：",
                    "1) 身份段 — 来自 .agent/ 已发布配置（IDENTITY=身份设定, USER=用户画像, SOUL=人格与表达方式, AGENTS=行为规则）",
                    "2) smart_preload — 对话沉淀的 USER_IDENTITY / USER_PREFERENCE 等记忆",
                    "冲突时优先级：",
                    "  · AGENTS 行为规则 — 绝对优先，任何记忆不得覆盖或违背",
                    "  · IDENTITY 分身身份 — 以 .agent 为准；记忆不得改写「分身是谁」",
                    "  · USER + SOUL 默认画像/风格 — 以 .agent 为默认；仅当 ACTIVE 来源、衰减后置信度≥0.85、且为当前用户明确个性化事实时，可覆盖对应点",
                    "  · PASSIVE 归档/抽取的身份/偏好记忆与 .agent 冲突 — 忽略记忆，保留 .agent",
                    "  · 高影响差异（医疗/隐私/权限）— 向用户确认，勿静默切换",
                    "长期有效变更应更新 .agent 并发布，而非仅写入记忆。",
                    "</conflict-policy>"
            );
        }
        return String.join("\n",
                "<conflict-policy>",
                "Avatar runtime has two persona layers:",
                "1) Identity segment — published .agent config (IDENTITY, USER, SOUL, AGENTS)",
                "2) smart_preload — USER_IDENTITY / USER_PREFERENCE memories from conversations",
                "On conflict:",
                "  · AGENTS behavior rules — absolute priority; memories must not override",
                "  · IDENTITY (avatar role) — .agent wins; memories must not redefine the avatar",
                "  · USER + SOUL defaults — .agent is default; ACTIVE memories with decayed confidence≥0.85 may override specific user facts",
                "  · PASSIVE identity/preference memories conflicting with .agent — ignore memory",
                "  · High-impact differences — ask the user; do not silently switch",
                "Durable changes should update .agent and republish, not rely on memory alone.",
                "</conflict-policy>"
        );
    }

    public static String preloadPreamble() {
        if (isZh()) {
            return "<memory-avatar-policy>\n"
                    + "以下记忆是当前用户的个性化补充；与身份段 .agent 基线冲突时按 <conflict-policy> 执行。\n"
                    + "</memory-avatar-policy>\n\n";
        }
        return "<memory-avatar-policy>\n"
                + "Memories below supplement the user; on conflict with the identity segment follow <conflict-policy>.\n"
                + "</memory-avatar-policy>\n\n";
    }

    /** 当前请求的分身 .agent 组合 prompt；非分身返回 null */
    public static String resolveBaselinePrompt() {
        DigitalSpaceSpaceRef ref = RequestCtx.currentDigitalSpaceRef();
        if (ref == null || ref.type() != DigitalSpaceSpaceRef.SpaceType.AVATAR) {
            return null;
        }
        String agentName = ref.runtimeId();
        if (agentName == null || agentName.isBlank()) {
            return null;
        }
        if (AgentService.INSTANCE == null) {
            return null;
        }
        AgentInfo agent = AgentService.INSTANCE.getAgent(agentName);
        if (!AvatarHelper.isAvatar(agent)) {
            return null;
        }
        String prompt = agent.getPrompt();
        return prompt != null && !prompt.isBlank() ? prompt : null;
    }

    public static List<Memory> filterPreload(List<Memory> candidates, String baselinePrompt) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        if (baselinePrompt == null || baselinePrompt.isBlank()) {
            return candidates;
        }
        List<Memory> kept = new ArrayList<>();
        for (Memory memory : candidates) {
            if (includeInPreload(memory, baselinePrompt)) {
                kept.add(memory);
            }
        }
        return kept;
    }

    static boolean includeInPreload(Memory memory, String baselinePrompt) {
        if (memory == null || memory.getContent() == null || memory.getContent().isBlank()) {
            return false;
        }
        if (isDuplicateOfBaseline(memory.getContent(), baselinePrompt)) {
            return false;
        }
        MemoryType type = memory.getType();
        if (!isUserPersonaType(type)) {
            return true;
        }
        MemorySource source = MemorySource.fromString(memory.getSource());
        if (source == MemorySource.PASSIVE) {
            double confidence = ConfidenceCalculator.decay(memory);
            if (confidence < PASSIVE_PRELOAD_MIN_CONFIDENCE) {
                return false;
            }
        }
        return true;
    }

    /** USER_IDENTITY / USER_PREFERENCE 等与 .agent 重复时不写入记忆 */
    public static boolean shouldRejectWrite(MemoryType type, String content, String baselinePrompt) {
        if (baselinePrompt == null || baselinePrompt.isBlank() || content == null || content.isBlank()) {
            return false;
        }
        if (!isUserPersonaType(type)) {
            return false;
        }
        return isDuplicateOfBaseline(content, baselinePrompt);
    }

    static boolean isUserPersonaType(MemoryType type) {
        if (type == null) {
            return false;
        }
        if (type == MemoryType.USER_IDENTITY || type == MemoryType.USER_PREFERENCE || type == MemoryType.EMOTION) {
            return true;
        }
        return type.getCategory() == MemoryType.USER && type.isSubType();
    }

    static boolean isDuplicateOfBaseline(String content, String baselinePrompt) {
        String normalizedContent = normalize(content);
        if (normalizedContent.length() < MIN_DUPLICATE_CHARS) {
            return false;
        }
        String normalizedBaseline = normalize(baselinePrompt);
        if (normalizedBaseline.contains(normalizedContent)) {
            return true;
        }
        for (String line : baselinePrompt.split("\n")) {
            String normalizedLine = normalize(line);
            if (normalizedLine.length() >= MIN_DUPLICATE_CHARS
                    && normalizedContent.contains(normalizedLine)) {
                return true;
            }
        }
        return false;
    }

    static String normalize(String text) {
        if (text == null) {
            return "";
        }
        return text.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }
}
