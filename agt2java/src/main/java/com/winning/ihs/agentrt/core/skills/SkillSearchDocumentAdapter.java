package com.winning.ihs.agentrt.core.skills;

import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.find.engine.L4Scorer;
import com.winning.ihs.agentrt.find.engine.L4WeightedFieldScorer;

import java.util.List;
import java.util.stream.Collectors;

public final class SkillSearchDocumentAdapter {

    private SkillSearchDocumentAdapter() {}

    public static SearchDocument toDocument(SkillInfo skill) {
        SkillMetadata meta = skill.getMetadata();
        var fields = new java.util.LinkedHashMap<String, String>();
        String displayName = displayName(skill);
        fields.put("name", displayName);
        fields.put("description", skill.getDescription() != null ? skill.getDescription() : "");
        fields.put("tags", meta.getTags().stream().collect(Collectors.joining(" ")));
        fields.put("category", meta.getCategory() != null ? meta.getCategory() : "");
        fields.put("priority", String.valueOf(meta.getPriority()));
        String text = fields.entrySet().stream()
                .filter(e -> !"priority".equals(e.getKey()))
                .map(java.util.Map.Entry::getValue)
                .filter(v -> v != null && !v.isBlank())
                .collect(Collectors.joining(" "));
        return SearchDocument.of(skill.getName(), text, fields);
    }

    private static String displayName(SkillInfo skill) {
        String name = skill.getName();
        if (name == null) {
            return "";
        }
        if (name.startsWith("skill:")) {
            return name.substring("skill:".length());
        }
        int slash = name.lastIndexOf('/');
        if (slash >= 0 && slash < name.length() - 1) {
            return name.substring(slash + 1);
        }
        return name;
    }
}
