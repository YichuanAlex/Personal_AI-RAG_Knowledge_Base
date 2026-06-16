package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.core.project.Instance;

import java.util.Date;

/** 运行时环境块 {@code <env>}。 */
final class EnvPromptBuilder {

    private EnvPromptBuilder() {
    }

    static String buildEnvBlock(String modelId) {
        StringBuilder sb = new StringBuilder("\n\n<env>\n");
        sb.append("  model: ").append(modelId).append("\n");
        sb.append("  cwd: ").append(Instance.directory()).append("\n");
        sb.append("  platform: ").append(System.getProperty("os.name").toLowerCase()).append("\n");
        sb.append("  date: ").append(new Date()).append("\n");
        sb.append("</env>");
        return sb.toString();
    }
}
