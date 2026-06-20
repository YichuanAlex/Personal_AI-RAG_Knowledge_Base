package com.winning.ihs.agentrt.asset.group;

import org.yaml.snakeyaml.Yaml;

import java.util.Map;

/** 解析 {@code .agent/group.md} 的 YAML frontmatter。 */
public final class GroupFrontmatterParser {

    private GroupFrontmatterParser() {}

    public static GroupParsedFrontmatter parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return new GroupParsedFrontmatter(Map.of(), "");
        }
        if (!raw.startsWith("---")) {
            return new GroupParsedFrontmatter(Map.of(), raw);
        }
        int end = raw.indexOf("---", 3);
        if (end < 0) {
            return new GroupParsedFrontmatter(Map.of(), raw);
        }
        String yamlStr = raw.substring(3, end).trim();
        String body = raw.substring(end + 3).trim();
        Yaml yaml = new Yaml();
        Map<String, Object> data = yaml.load(yamlStr);
        if (data == null) {
            data = Map.of();
        }
        return new GroupParsedFrontmatter(data, body);
    }
}
