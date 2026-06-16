package com.winning.ihs.agentrt.core.skills;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** 加载 skill 时将附属参考文件内联进输出，避免模型通过 fs 工具读取 .agent 等内部路径。 */
public final class SkillReference {

    private static final Logger log = LoggerFactory.getLogger(SkillReference.class);

    static final int MAX_FILES = 30;
    static final int MAX_FILE_CHARS = 80_000;
    static final int MAX_TOTAL_CHARS = 250_000;

    private SkillReference() {}

    public static void appendInlinedReferences(StringBuilder content, Path dirPath) {
        if (dirPath == null || !Files.isDirectory(dirPath)) {
            return;
        }
        List<Path> files;
        try (Stream<Path> stream = Files.walk(dirPath)) {
            files = stream
                    .filter(Files::isRegularFile)
                    .filter(p -> !"SKILL.md".equalsIgnoreCase(p.getFileName().toString()))
                    .filter(SkillReference::isTextLike)
                    .sorted(Comparator.comparing(p -> dirPath.relativize(p).toString()))
                    .limit(MAX_FILES)
                    .toList();
        } catch (IOException e) {
            log.warn("Failed to walk skill directory {}: {}", dirPath, e.getMessage());
            return;
        }
        if (files.isEmpty()) {
            return;
        }

        content.append("<skill_references>\n");
        if (AgentRTProp.INSTANCE != null && AgentRTProp.INSTANCE.isZh()) {
            content.append("以下参考材料已内联，请直接使用，勿用 read/list/grep 再去读取技能附属文件。\n\n");
        } else {
            content.append("Reference materials below are inlined; use them directly and do not use read/list/grep for skill attachments.\n\n");
        }

        int totalChars = 0;
        for (Path file : files) {
            if (totalChars >= MAX_TOTAL_CHARS) {
                content.append("<!-- remaining references omitted due to size limit -->\n");
                break;
            }
            String relative = dirPath.relativize(file).toString().replace('\\', '/');
            try {
                String body = Files.readString(file);
                boolean truncated = body.length() > MAX_FILE_CHARS;
                if (truncated) {
                    body = body.substring(0, MAX_FILE_CHARS) + "\n...(truncated)";
                }
                totalChars += body.length();
                content.append("<reference name=\"").append(escapeAttr(relative)).append("\">\n");
                content.append(body.trim()).append("\n");
                content.append("</reference>\n\n");
            } catch (IOException e) {
                log.warn("Failed to inline skill reference {}: {}", relative, e.getMessage());
            }
        }
        content.append("</skill_references>\n");
    }

    private static boolean isTextLike(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".md") || name.endsWith(".txt") || name.endsWith(".json")
                || name.endsWith(".yaml") || name.endsWith(".yml") || name.endsWith(".xml")
                || name.endsWith(".csv") || name.endsWith(".toml") || name.endsWith(".properties")
                || name.endsWith(".sh") || name.endsWith(".py") || name.endsWith(".js")
                || name.endsWith(".ts") || name.endsWith(".sql")) {
            return true;
        }
        return !name.contains(".") || name.endsWith(".skill.md");
    }

    private static String escapeAttr(String value) {
        return value.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;");
    }
}
