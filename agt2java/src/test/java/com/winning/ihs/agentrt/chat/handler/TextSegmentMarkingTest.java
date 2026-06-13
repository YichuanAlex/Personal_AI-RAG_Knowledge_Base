package com.winning.ihs.agentrt.chat.handler;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TextSegmentMarkingTest {

    @Test
    void markTransitionWritesMetadataSegment() {
        MessagePart part = MessagePart.builder().type(MsgPartType.TEXT).id("p1").text("我先查一下").build();
        TextSegmentMarking.mark(part, TextSegmentMarking.TRANSITION);
        assertThat(part.getMetadata()).containsEntry(TextSegmentMarking.METADATA_KEY, TextSegmentMarking.TRANSITION);
    }

    @Test
    void markResponsePreservesExistingMetadata() {
        Map<String, Object> existing = new LinkedHashMap<>();
        existing.put("source", "stream");
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.TEXT)
                .id("p2")
                .text("最终回复")
                .metadata(existing)
                .build();
        TextSegmentMarking.mark(part, TextSegmentMarking.RESPONSE);
        assertThat(part.getMetadata())
                .containsEntry("source", "stream")
                .containsEntry(TextSegmentMarking.METADATA_KEY, TextSegmentMarking.RESPONSE);
    }
}
