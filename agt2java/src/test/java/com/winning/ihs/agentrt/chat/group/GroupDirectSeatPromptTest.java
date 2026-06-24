package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.asset.group.GroupMember;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GroupDirectSeatPromptTest {

    @Test
    void keepsRawUserTextWithMentions() {
        String raw = "@龙一与中军研判师 @资金面验真分析师 你们有什么技能，有哪些连接器？";
        assertThat(GroupDirectSeatPrompt.resolveUserContent(raw, "ses_test"))
                .isEqualTo(raw);
    }

    @Test
    void mentionOnlyFallsBackToNullWhenNoPriorMessage() {
        assertThat(GroupDirectSeatPrompt.resolveUserContent("@龙一与中军研判师", "ses_empty"))
                .isEqualTo("@龙一与中军研判师");
    }

    @Test
    void extraSystemPromptForQaDoesNotRequireMarketMcp() {
        GroupMember member = new GroupMember();
        member.setId("ldrone");
        member.setDisplayName("龙一与中军研判师");
        String sys = GroupDirectSeatPrompt.buildExtraSystemPrompt(
                UtteranceKind.DIRECT_QA, member, 2, "ses_test");
        assertThat(sys).contains("龙一与中军研判师");
        assertThat(sys).contains("技能");
        assertThat(sys).contains("勿替其他成员");
        assertThat(sys).doesNotContain("<user-topic>");
    }

    @Test
    void extraSystemPromptForReviewMentionsCritique() {
        GroupMember member = new GroupMember();
        member.setId("fundfl");
        member.setDisplayName("资金面验真分析师");
        String sys = GroupDirectSeatPrompt.buildExtraSystemPrompt(
                UtteranceKind.DIRECT_REVIEW, member, 1, "ses_test");
        assertThat(sys).contains("点评");
        assertThat(sys).doesNotContain("<prior-turns>");
    }
}
