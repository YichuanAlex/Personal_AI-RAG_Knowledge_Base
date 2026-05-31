package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.msg.core.MessageCreate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MemoryExtractorTest {

    private static final String USER = "usr_test";
    private static final String DIR = "memory";

    @AfterEach
    void cleanup() {
        MemoryExtractor.clearSessionTracking("ses_md");
    }

    @Test
    void extractFromMessages_outputsMarkdownFromTextParts() {
        List<com.winning.ihs.agentrt.msg.core.ChatMessage> messages = List.of(
                MessageCreate.createUserMessage("ses_md", "我喜欢使用 PostgreSQL 存储记忆"),
                MessageCreate.createAssistantMessage("ses_md", "glm", "p"));

        MemoryExtractor.ExtractionResult result =
                MemoryExtractor.extractFromMessages("ses_md", USER, DIR, messages);

        assertThat(result.isSafe()).isTrue();
        assertThat(result.getContent()).startsWith("## 会话摘录");
        assertThat(result.getContent()).contains("PostgreSQL");
        assertThat(result.getContent()).doesNotContain("{\"agent\"");
    }

    @Test
    void extractFromTranscript_stillProducesMarkdown() {
        MemoryExtractor.ExtractionResult result = MemoryExtractor.extractFromTranscript(
                "ses_tr", USER, DIR,
                List.of("USER: 我喜欢 Python", "ASSISTANT: 好的"));
        assertThat(result.isSafe()).isTrue();
        assertThat(result.getContent()).startsWith("## 会话摘录");
    }
}
