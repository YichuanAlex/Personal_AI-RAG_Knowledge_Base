package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupMember;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DirectKindInferTest {

    @Test
    void infersDirectQaForSkillsQuestion() {
        assertThat(DirectKindInfer.infer("你有什么技能", GroupRouting.empty()))
                .isEqualTo(UtteranceKind.DIRECT_QA);
        assertThat(DirectKindInfer.infer("有哪些连接器", GroupRouting.empty()))
                .isEqualTo(UtteranceKind.DIRECT_QA);
    }

    @Test
    void infersDirectReviewForOpinionQuestion() {
        assertThat(DirectKindInfer.infer("你觉得上面的分析如何", GroupRouting.empty()))
                .isEqualTo(UtteranceKind.DIRECT_REVIEW);
    }

    @Test
    void infersDirectTaskForAnalysisAsk() {
        assertThat(DirectKindInfer.infer("今天主线怎么看", GroupRouting.empty()))
                .isEqualTo(UtteranceKind.DIRECT_TASK);
    }

    @Test
    void explicitUtteranceKindWins() {
        GroupRouting r = GroupRouting.empty();
        r.setUtteranceKind(UtteranceKind.DIRECT_TASK);
        assertThat(DirectKindInfer.infer("你有什么技能", r))
                .isEqualTo(UtteranceKind.DIRECT_TASK);
    }
}
