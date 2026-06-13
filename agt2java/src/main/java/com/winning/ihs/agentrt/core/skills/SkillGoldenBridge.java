package com.winning.ihs.agentrt.core.skills;

import com.winning.ihs.agentrt.find.model.SearchDocument;

import java.util.Arrays;
import java.util.List;

/** Golden dataset ↔ SkillInfo 转换 */
public final class SkillGoldenBridge {

    private SkillGoldenBridge() {}

    public static SkillInfo toSkillInfo(SearchDocument doc) {
        java.util.Map<String, String> f = doc.getFields();
        String id = doc.getId();
        String displayName = f.getOrDefault("name", id);
        String description = f.getOrDefault("description", doc.getText());
        String category = blankToNull(f.get("category"));
        String trigger = blankToNull(f.get("trigger"));
        List<String> tags = parseTags(f.get("tags"));
        int priority = parsePriority(f.get("priority"));

        return SkillInfo.builder()
                .name(id)
                .description(description)
                .content("bench stub")
                .directory("/bench/" + displayName)
                .bundleId("bench")
                .metadata(SkillMetadata.builder()
                        .category(category)
                        .trigger(trigger)
                        .tags(tags)
                        .priority(priority)
                        .build())
                .build();
    }

    public static List<SkillInfo> toSkillInfos(List<SearchDocument> docs) {
        return docs.stream().map(SkillGoldenBridge::toSkillInfo).toList();
    }

    private static List<String> parseTags(String tagField) {
        if (tagField == null || tagField.isBlank()) {
            return List.of();
        }
        return Arrays.stream(tagField.split("[\\s,]+"))
                .filter(t -> !t.isBlank())
                .toList();
    }

    private static int parsePriority(String value) {
        if (value == null || value.isBlank()) {
            return 50;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return 50;
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
