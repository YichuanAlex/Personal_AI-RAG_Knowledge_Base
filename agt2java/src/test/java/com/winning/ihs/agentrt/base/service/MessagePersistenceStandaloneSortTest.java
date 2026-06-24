package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.StoreConfig;
import com.winning.ihs.agentrt.core.project.Storage;
import com.winning.ihs.agentrt.core.project.StorageTestSupport;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * standalone 磁盘模式：消息须按 time.created 排序，不能依赖 msg ID 字典序
 * （JVM 重启后 nanoTime 归零会导致 ID 与时间序脱钩）。
 */
class MessagePersistenceStandaloneSortTest {

    private static final String SESSION_ID = "ses_sort_test";

    @TempDir
    Path runRoot;

    private StoreConfig.Mode originalStoreMode;
    private AutoCloseable storageScope;
    private MessagePersistenceService persistence;

    @BeforeEach
    void setUp() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalStoreMode = props.getStore().getMode();
        props.setRootDir(runRoot.toString());
        props.getStore().setMode("disk");
        storageScope = StorageTestSupport.isolate(runRoot);
        persistence = new MessagePersistenceService(new MessageCacheManager(1000L, 60L));
    }

    @AfterEach
    void tearDown() throws Exception {
        if (storageScope != null) {
            storageScope.close();
        }
        AgentRTProp.INSTANCE.getStore().setMode(
                originalStoreMode == StoreConfig.Mode.DB ? "db" : "disk");
    }

    @Test
    void getMessagesFromDb_sortsByCreatedAtNotMessageId() {
        writeMessage("msg_733092253016375", 1_000L);
        writeMessage("msg_3907616134333", 2_000L);
        writeMessage("msg_4989176401916", 3_000L);

        List<ChatMessage> loaded = persistence.getMessagesFromDb(SESSION_ID);

        assertThat(loaded).extracting(m -> m.getInfo().getId())
                .containsExactly(
                        "msg_733092253016375",
                        "msg_3907616134333",
                        "msg_4989176401916");
    }

    private static void writeMessage(String messageId, long createdAt) {
        MessageInfo info = MessageInfo.infoBuilder()
                .id(messageId)
                .sessionId(SESSION_ID)
                .build();
        info.setTime(Map.of("created", createdAt));
        Storage.write(new String[]{"message", SESSION_ID, messageId}, info);
    }
}
