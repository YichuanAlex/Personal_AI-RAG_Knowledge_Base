package com.winning.ihs.agentrt.chat.message;

import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.chat.group.GroupRouting;
import com.winning.ihs.agentrt.chat.group.UtteranceKind;
import com.winning.ihs.agentrt.chat.group.GroupSessionState;
import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupMember;
import com.winning.ihs.agentrt.core.project.StorageTestSupport;
import com.winning.ihs.agentrt.msg.user.UserMessageQueue;
import com.winning.ihs.agentrt.msg.user.UserMessageQueueFlusher;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class UserMessageQueueFlusherTest {

    @TempDir
    Path tempDir;

    private AutoCloseable storageScope;
    private String sessionId;
    private MessageService originalMessageService;

    @BeforeEach
    void setUp() throws Exception {
        storageScope = StorageTestSupport.isolate(tempDir);
        sessionId = "ses_flush_" + System.nanoTime();
        GroupSessionState.forSession(sessionId).start("stock-team");

        originalMessageService = MessageService.INSTANCE;
        MessageService mockMessage = mock(MessageService.class);
        when(mockMessage.getOrCreateSessionMessages(anyString())).thenReturn(new ArrayList<>());
        MessageService.INSTANCE = mockMessage;
        new GlobalBus();
    }

    @AfterEach
    void tearDown() throws Exception {
        MessageService.INSTANCE = originalMessageService;
        UserMessageQueue.clear(sessionId);
        GroupSessionState.remove(sessionId);
        if (storageScope != null) storageScope.close();
    }

    @Test
    void flushHostContinueSetsLastUtteranceKind() {
        GroupInfo group = sampleGroup();
        GroupSessionState gdc = GroupSessionState.forSession(sessionId);

        GroupRouting routing = GroupRouting.empty();
        routing.setSlashCommand("continue");
        routing.setMode(GroupRouting.Mode.host);
        routing.setUtteranceKind(UtteranceKind.CONTINUE);
        UserMessageQueue.enqueue(sessionId, "请结合上文继续", routing);

        UserMessageQueueFlusher.Result result = UserMessageQueueFlusher.flush(
                sessionId, "stkhds", "glm-test", "/tmp", group, gdc);

        assertThat(result.flushedCount()).isEqualTo(1);
        assertThat(result.directDispatched()).isFalse();
        assertThat(result.lastDecision()).isNotNull();
        assertThat(result.lastDecision().utteranceKind()).isEqualTo(UtteranceKind.CONTINUE);
        assertThat(gdc.getLastUtteranceKind()).isEqualTo(UtteranceKind.CONTINUE);
        assertThat(UserMessageQueue.depth(sessionId)).isZero();
    }

    @Test
    void enqueuePersistsGroupRoutingMetadata() {
        GroupRouting routing = GroupRouting.empty();
        routing.setMode(GroupRouting.Mode.direct);
        routing.setSeatIds(java.util.List.of("emolin"));
        routing.setSource("chip");
        UserMessageQueue.Item item = UserMessageQueue.enqueue(sessionId, "你有什么技能", routing);
        assertThat(item).isNotNull();
        assertThat(item.groupRouting()).isNotNull();
        assertThat(item.groupRouting().get("mode")).isEqualTo("direct");
    }

    private static GroupInfo sampleGroup() {
        GroupInfo g = new GroupInfo();
        g.setId("stock-team");
        g.setCoordinatorAgent("stkhds");
        GroupMember emolin = new GroupMember();
        emolin.setId("emolin");
        emolin.setDisplayName("情绪主线席");
        g.setMembers(java.util.List.of(emolin));
        return g;
    }
}
