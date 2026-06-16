package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.avatar.AvatarHelper;
import com.winning.ihs.agentrt.core.avatar.AvatarMemoryConflictPolicy;

/** 分身记忆冲突策略块。 */
final class AvatarPromptBuilder {

    private AvatarPromptBuilder() {
    }

    static String buildAvatarConflictPolicyBlock(AgentInfo agent) {
        if (!AvatarHelper.isAvatar(agent)) {
            return "";
        }
        return "\n\n" + AvatarMemoryConflictPolicy.promptBlock();
    }
}
