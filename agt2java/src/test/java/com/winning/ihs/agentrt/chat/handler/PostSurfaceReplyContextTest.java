package com.winning.ihs.agentrt.chat.handler;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PostSurfaceReplyContextTest {

    private static final String SESSION = "ses_test";

    @AfterEach
    void tearDown() {
        PostSurfaceReplyContext.clear(SESSION);
    }

    @Test
    void markPendingAndConsumeTagsPartAsResponse() {
        PostSurfaceReplyContext.markPending(SESSION, 1_000L);
        assertThat(PostSurfaceReplyContext.isPending(SESSION)).isTrue();

        Long completedAt = PostSurfaceReplyContext.consumePending(SESSION);
        assertThat(completedAt).isEqualTo(1_000L);
        assertThat(PostSurfaceReplyContext.isPending(SESSION)).isFalse();

        MessagePart part = MessagePart.builder().type(MsgPartType.TEXT).id("p1").text("").build();
        PostSurfaceReplyContext.tagAfterSurfaceInteract(part, completedAt);

        assertThat(PostSurfaceReplyContext.isAfterSurfaceInteractPart(part)).isTrue();
        assertThat(part.getMetadata())
                .containsEntry(TextSegmentMarking.METADATA_KEY, TextSegmentMarking.RESPONSE)
                .containsEntry(PostSurfaceReplyContext.METADATA_FLAG, true)
                .containsEntry("interactCompletedAt", 1_000L);
    }

    @Test
    void resolveStreamSegmentKeepsResponseForAfterSurfaceTextEvenWithToolCalls() {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put(PostSurfaceReplyContext.METADATA_FLAG, true);
        MessagePart part = MessagePart.builder().type(MsgPartType.TEXT).id("p1").text("总结").metadata(meta).build();

        assertThat(PostSurfaceReplyContext.resolveStreamSegment(part, false, true))
                .isEqualTo(TextSegmentMarking.RESPONSE);
    }

    @Test
    void resolveStreamSegmentUsesLegacyRulesForNormalText() {
        MessagePart part = MessagePart.builder().type(MsgPartType.TEXT).id("p1").text("过渡").build();

        assertThat(PostSurfaceReplyContext.resolveStreamSegment(part, false, true))
                .isEqualTo(TextSegmentMarking.TRANSITION);
        assertThat(PostSurfaceReplyContext.resolveStreamSegment(part, false, false))
                .isEqualTo(TextSegmentMarking.RESPONSE);
        assertThat(PostSurfaceReplyContext.resolveStreamSegment(part, true, false))
                .isEqualTo(TextSegmentMarking.TRANSITION);
    }
}
