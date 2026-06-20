package com.winning.ihs.agentrt.chat.group;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GroupIntentDetectorTest {

    @Test
    void detectsExecuteIntent() {
        assertThat(GroupIntentDetector.detect("别讨论了，直接拉报告")).isEqualTo(GroupIntentDetector.Intent.EXECUTE);
    }

    @Test
    void detectsDiscussIntent() {
        assertThat(GroupIntentDetector.detect("讨论一下卫宁健康值不值得")).isEqualTo(GroupIntentDetector.Intent.DISCUSS);
    }

    @Test
    void announcesDiscussionEnd() {
        assertThat(GroupIntentDetector.announcesDiscussionEnd("各方意见已齐，会商结束")).isTrue();
        assertThat(GroupIntentDetector.announcesDiscussionEnd("进入执行阶段")).isTrue();
    }
}
