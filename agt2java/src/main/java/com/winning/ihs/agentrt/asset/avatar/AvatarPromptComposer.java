package com.winning.ihs.agentrt.asset.avatar;

import com.winning.ihs.agentrt.asset.space.DgSpacePaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 分身人格文件组合。
 *
 * <p>v2：{@code agent.md} 正文 → 身份设定；
 * {@code .agent/person/user.md}、{@code soul.md}、{@code rules.md}。
 */
public final class AvatarPromptComposer {

    private record Personality(String identity, String user, String soul, String rules) {}

    private AvatarPromptComposer() {}

    /** 以 {@code agent.md} 正文为身份设定，叠加 person/ 下 user/soul/rules。 */
    public static String composeWithIdentity(Path dotAgentDir, String identityBody) {
        if (dotAgentDir == null || !Files.isDirectory(dotAgentDir)) {
            return identityBody != null ? identityBody.trim() : "";
        }
        Path personDir = dotAgentDir.resolve(DgSpacePaths.AVATAR_PERSON_DIR);
        String identity = identityBody != null ? identityBody.trim() : "";
        return compose(new Personality(
                identity,
                readRequired(personDir.resolve(DgSpacePaths.AVATAR_USER_FILE)),
                readRequired(personDir.resolve(DgSpacePaths.AVATAR_SOUL_FILE)),
                readRequired(personDir.resolve(DgSpacePaths.AVATAR_RULES_FILE))
        ));
    }

    private static String compose(Personality p) {
        StringBuilder sb = new StringBuilder();
        appendSection(sb, "身份设定", p.identity());
        appendSection(sb, "用户画像", p.user());
        appendSection(sb, "灵魂文件", p.soul());
        appendSection(sb, "行为准则", p.rules());
        return sb.toString().trim();
    }

    private static void appendSection(StringBuilder sb, String title, String body) {
        if (body == null || body.isBlank()) return;
        if (!sb.isEmpty()) sb.append("\n\n");
        sb.append("## ").append(title).append("\n\n").append(body);
    }

    private static String readRequired(Path file) {
        try {
            return Files.readString(file).trim();
        } catch (IOException e) {
            return "";
        }
    }
}
