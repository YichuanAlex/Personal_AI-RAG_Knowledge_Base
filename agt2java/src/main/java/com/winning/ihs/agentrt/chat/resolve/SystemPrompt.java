package com.winning.ihs.agentrt.chat.resolve;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.agents.AgentDefaults;
import com.winning.ihs.agentrt.core.agents.AgentInfo;

import java.util.List;
import java.util.Map;

/**
 * System prompt builder — constructs system prompt from agent config + session context.
 *
 * Selects the appropriate system prompt template based on the LLM model,
 * injects runtime environment information, and merges with agent-specific prompt text.
 */
public class SystemPrompt {
    private static final Logger log = LoggerFactory.getLogger(SystemPrompt.class); // 日志器



    /**
     * Build the full system prompt for a session.
     *
     * @param sessionId  the session ID
     * @param agentName  the agent name (e.g. "build", "ask", "explore")
     * @return the constructed system prompt string
     */

    public String build(String sessionId, String agentName) {
        log.debug("Building system prompt for session={}, agent={}", sessionId, agentName);

        Map<String, AgentInfo> defaults = AgentDefaults.buildMap();
        AgentInfo agent = defaults.get(agentName);

        String basePrompt;
        if (agent != null && agent.getPrompt() != null) {
            basePrompt = agent.getPrompt();
        } else {
            basePrompt = defaultPrompt();
        }

        StringBuilder sb = new StringBuilder();
        sb.append(basePrompt);

        // Append environment info
        sb.append("\n\n");
        sb.append(SystemPromptTexts.sessionEnvironment(agentName, sessionId));

        log.debug("System prompt built successfully for session={}", sessionId);
        return sb.toString();
    }

    /**
     * Return the instruction header text.
     */
    public static String instructions() {
        return SystemPromptTexts.instructions();
    }

    /**
     * Select system prompt template by model — mirrors TS SystemPrompt.provider(model).
     */
    public static List<String> provider(String modelId) {
        if (modelId.contains("claude")) {
            return List.of(anthropicPrompt());
        }
        if (modelId.contains("gpt-5")) {
            return List.of(codexPrompt());
        }
        if (modelId.contains("gpt-") || modelId.contains("o1") || modelId.contains("o3")) {
            return List.of(beastPrompt());
        }
        if (modelId.contains("gemini-")) {
            return List.of(geminiPrompt());
        }
        return List.of(defaultPrompt());
    }

    /**
     * Generate environment description.
     */
    public static List<String> environment(String modelId, String providerId,
                                            String workingDirectory, boolean isGitRepo) {
        return List.of(SystemPromptTexts.modelEnvironment(modelId, providerId, workingDirectory, isGitRepo));
    }

    // ===== Prompt templates =====

    private static String anthropicPrompt() {
        return SystemPromptTexts.anthropicPrompt();
    }

    private static String codexPrompt() {
        return SystemPromptTexts.codexPrompt();
    }

    private static String beastPrompt() {
        return SystemPromptTexts.beastPrompt();
    }

    private static String geminiPrompt() {
        return SystemPromptTexts.geminiPrompt();
    }

    private static String defaultPrompt() {
        return SystemPromptTexts.defaultPrompt();
    }

}