package com.winning.ihs.agentrt.asset.avatar;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 分身人格文件加载与组合 — 对应 TS AvatarPromptComposer.ts。
 *
 * <p>.agent/ 文件与 prompt 段落：
 * IDENTITY.md → 身份设定；USER.md → 用户画像；SOUL.md → 人格与表达方式；AGENTS.md → 行为规则。
 */
public class AvatarPromptComposer {

    private record Personality(String soul, String user, String identity, String agentsRules) {}

    public static String loadComposedPersonality(Path instanceDir) {
        return compose(loadPersonality(instanceDir));
    }

    private static Personality loadPersonality(Path instanceDir) {
        Path dotAgent = instanceDir.resolve(".agent");
        if (Files.isDirectory(dotAgent)) {
            return new Personality(
                    readTrimmed(dotAgent.resolve("SOUL.md")),
                    readTrimmed(dotAgent.resolve("USER.md")),
                    readTrimmed(dotAgent.resolve("IDENTITY.md")),
                    readTrimmed(dotAgent.resolve("AGENTS.md"))
            );
        }
        Path personalityDir = instanceDir.resolve("personality");
        return new Personality(
                readTrimmed(personalityDir.resolve("soul.md")),
                readTrimmed(personalityDir.resolve("user.md")),
                readTrimmed(personalityDir.resolve("identity.md")),
                ""
        );
    }

    /** 从 {@code .agent/} 目录组合 SOUL / IDENTITY / USER / AGENTS.md 为 prompt */
    public static String loadFromDotAgent(Path dotAgentDir) {
        if (dotAgentDir == null || !Files.isDirectory(dotAgentDir)) {
            return "";
        }
        return compose(new Personality(
                readTrimmed(dotAgentDir.resolve("SOUL.md")),
                readTrimmed(dotAgentDir.resolve("USER.md")),
                readTrimmed(dotAgentDir.resolve("IDENTITY.md")),
                readTrimmed(dotAgentDir.resolve("AGENTS.md"))
        ));
    }

    private static String compose(Personality p) {
        StringBuilder sb = new StringBuilder();
        appendSection(sb, "身份设定", p.identity());
        appendSection(sb, "用户画像", p.user());
        appendSection(sb, "人格与表达方式", p.soul());
        appendSection(sb, "行为规则", p.agentsRules());
        return sb.toString().trim();
    }

    private static void appendSection(StringBuilder sb, String title, String body) {
        if (body == null || body.isBlank()) return;
        if (!sb.isEmpty()) sb.append("\n\n");
        sb.append("## ").append(title).append("\n\n").append(body);
    }

    private static String readTrimmed(Path file) {
        try {
            return Files.readString(file).trim();
        } catch (IOException e) {
            return "";
        }
    }
}
