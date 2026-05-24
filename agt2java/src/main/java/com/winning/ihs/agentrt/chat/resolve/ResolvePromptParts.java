package com.winning.ihs.agentrt.chat.resolve;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;


/**
 * Resolve prompt parts from template — mirrors TS session/prompt/core/ResolvePromptParts.ts 1:1.
 *
 * TS ResolvePromptParts.resolvePromptParts(template):
 * 1. Create initial text part from full template string
 * 2. Find file/agent references via ConfigMarkdown.files regex: [name](path)
 * 3. For each reference:
 *    - If path is a directory → FilePart with mime "application/x-directory"
 *    - If path is a file → FilePart with mime "text/plain"
 *    - If path doesn't exist and name matches an agent → AgentPart
 * 4. Deduplicate via seen Set
 *
 * Java adaptation: simplified version that creates text part + parses markdown links.
 * Full ConfigMarkdown.files regex support will be added when project module is available.
 */
public class ResolvePromptParts {

    /**
     * Resolve prompt template into message parts — mirrors TS ResolvePromptParts.resolvePromptParts(template).
     *
     * @param template The prompt template string
     * @return List of Part objects (text + file/agent references)
     */
    public static List<MessagePart> resolvePromptParts(String template) {
        if (template == null || template.isEmpty()) {
            return List.of();
        }

        List<MessagePart> parts = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        // Step 1: Create initial text part — mirrors TS first part
        String partId = "part_" + System.nanoTime();
        parts.add(MessagePart.textPart(partId, "", "", template));
        seen.add(partId);

        // Step 2-4: Parse markdown file references — mirrors TS ConfigMarkdown.files
        // Find [name](path) patterns in the template
        java.util.regex.Pattern pattern = java.util.regex.Pattern.compile("\\[([^\\]]+)\\]\\(([^)]+)\\)");
        java.util.regex.Matcher matcher = pattern.matcher(template);

        while (matcher.find()) {
            String name = matcher.group(1);
            String path = matcher.group(2);

            if (seen.contains(path)) continue;
            seen.add(path);

            // Create a text part representing the reference — mirrors TS resolveMatch
            // Full file/agent resolution pending project module
            String refPartId = "part_ref_" + System.nanoTime();
            parts.add(MessagePart.builder()
                    .type(MsgPartType.TEXT)
                    .id(refPartId)
                    .text("[File: " + path + "] — referenced as '" + name + "'")
                    .build());
        }

        return parts;
    }
}