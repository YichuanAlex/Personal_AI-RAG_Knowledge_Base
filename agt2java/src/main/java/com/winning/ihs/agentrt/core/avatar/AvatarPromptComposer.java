package com.winning.ihs.agentrt.core.avatar;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 分身人格文件加载与组合 — 对应 TS AvatarPromptComposer.ts。
 */
public class AvatarPromptComposer {

    public record Personality(String soul, String user, String identity) {}

    public static Personality loadPersonality(Path instanceDir) {
        Path dotAgent = instanceDir.resolve(".agent");
        if (Files.isDirectory(dotAgent)) {
            return new Personality(
                    readTrimmed(dotAgent.resolve("SOUL.md")),
                    readTrimmed(dotAgent.resolve("USER.md")),
                    readTrimmed(dotAgent.resolve("IDENTITY.md"))
            );
        }
        Path personalityDir = instanceDir.resolve("personality");
        return new Personality(
                readTrimmed(personalityDir.resolve("soul.md")),
                readTrimmed(personalityDir.resolve("user.md")),
                readTrimmed(personalityDir.resolve("identity.md"))
        );
    }

    /** 从 {@code .agent/} 目录组合 SOUL / IDENTITY / USER 为 prompt */
    public static String loadFromDotAgent(Path dotAgentDir) {
        if (dotAgentDir == null || !Files.isDirectory(dotAgentDir)) {
            return "";
        }
        return compose(new Personality(
                readTrimmed(dotAgentDir.resolve("SOUL.md")),
                readTrimmed(dotAgentDir.resolve("USER.md")),
                readTrimmed(dotAgentDir.resolve("IDENTITY.md"))
        ));
    }

    public static String compose(Personality p) {
        StringBuilder sb = new StringBuilder();
        appendSection(sb, "身份定义", p.identity());
        appendSection(sb, "行为准则", p.soul());
        appendSection(sb, "用户信息", p.user());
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