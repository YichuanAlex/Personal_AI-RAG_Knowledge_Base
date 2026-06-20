package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.core.skills.SkillFmt;
import com.winning.ihs.agentrt.core.skills.SkillInfo;
import com.winning.ihs.agentrt.core.skills.SkillService;

import java.util.List;

/** {@code <available_skills>} 摘要列表。 */
final class SkillsPromptBuilder extends AbsSysPromptBuilder {

    static final SkillsPromptBuilder INSTANCE = new SkillsPromptBuilder();

    private SkillsPromptBuilder() {
        super("skills");
    }

    @Override
    public String build(SysPromptContext ctx) {
        if (SkillService.INSTANCE == null) {
            return "";
        }
        List<SkillInfo> skills = SkillService.INSTANCE.listSkills();
        List<SkillInfo> filtered = SkillFmt.filterForAgent(skills, ctx.agent());
        if (filtered.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder("\n\n<available_skills>\n");
        if (zh()) {
            sb.append("任务匹配时用 skill 工具加载完整说明。\n");
        } else {
            sb.append("Use the skill tool to load full instructions when a task matches.\n");
        }
        sb.append(SkillFmt.fmtBrief(filtered));
        sb.append("\n</available_skills>");
        return sb.toString();
    }

    static String buildAvailableSkillsBlock(AgentInfo agent) {
        return INSTANCE.buildOrEmpty(new SysPromptContext(null, null, null, agent));
    }
}
