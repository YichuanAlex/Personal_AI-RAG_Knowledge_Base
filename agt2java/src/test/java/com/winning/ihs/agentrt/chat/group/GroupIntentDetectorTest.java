package com.winning.ihs.agentrt.chat.group;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GroupIntentDetectorTest {

    @Test
    void announcesDiscussionEnd() {
        assertThat(GroupIntentDetector.announcesDiscussionEnd("各方意见已齐，会商结束")).isTrue();
        assertThat(GroupIntentDetector.announcesDiscussionEnd("进入执行阶段")).isTrue();
        assertThat(GroupIntentDetector.announcesDiscussionEnd("继续讨论卫宁健康")).isFalse();
    }
}
