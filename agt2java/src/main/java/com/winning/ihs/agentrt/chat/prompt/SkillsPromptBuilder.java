package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.skills.SkillFmt;
import com.winning.ihs.agentrt.core.skills.SkillInfo;
import com.winning.ihs.agentrt.core.skills.SkillService;

import java.util.List;

/** {@code <available_skills>} 摘要列表。 */
final class SkillsPromptBuilder {

    private SkillsPromptBuilder() {
    }

    static String buildAvailableSkillsBlock(AgentInfo agent) {
        if (SkillService.INSTANCE == null) {
            return "";
        }
        List<SkillInfo> skills = SkillService.INSTANCE.listSkills();
        List<SkillInfo> filtered = SkillFmt.filterForAgent(skills, agent);
        if (filtered.isEmpty()) {
            return "";
        }
        boolean zh = AgentRTProp.INSTANCE.isZh();
        StringBuilder sb = new StringBuilder("\n\n<available_skills>\n");
        if (zh) {
            sb.append("任务匹配时用 skill 工具加载完整说明。\n");
        } else {
            sb.append("Use the skill tool to load full instructions when a task matches.\n");
        }
        sb.append(SkillFmt.fmtBrief(filtered));
        sb.append("\n</available_skills>");
        return sb.toString();
    }
}
