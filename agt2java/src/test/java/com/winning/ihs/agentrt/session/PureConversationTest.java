package com.winning.ihs.agentrt.session;

import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.base.service.SessionService;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.chat.core.PromptService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import com.winning.ihs.agentrt.testsupport.LlmApiTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

/**
    * CP3a — 纯对话链路端到端验证（无工具调用）
    * 验证流程：创建会话 → 发消息 → Agent 回复 → 多轮对话 → 消息持久化
    * 使用 true LLM API (DashScope)，验证 PromptService.mainLoop 完整链路
 */
@SpringBootTest(classes = com.winning.ihs.agentrt.app.main.AgentRTApplication.class)
@ActiveProfiles("local")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PureConversationTest {

    @Autowired
    private SessionService sessionService;

    @Autowired
    private PromptService promptService;

    @Autowired
    private MessageService messageService;

    private String sessionId;

    @Test
    @Order(1)
    void shouldCreateSession() {
        Session session = sessionService.create(
                "test_user", "test_project", "/tmp/test",
                "CP3a Pure Conversation Test");
        assertThat(session).isNotNull();
        assertThat(session.getId()).isNotEmpty();
        sessionId = session.getId();
        System.out.println("[CP3a] Created session: " + sessionId);
    }

    @Test
    @Order(2)
    void shouldGetSingleTurnReply() {
        LlmApiTestSupport.assumeLlmApiKeyPresent();
        assertThat(sessionId).as("session must be created first").isNotNull();

        ChatMessage response = promptService.prompt(
                sessionId, "你好，请用中文回复：1+1等于几？只输出数字。", "ask", null);

        assertThat(response).as("response should not be null").isNotNull();

        // 查找文本回复
        String text = response.getParts().stream()
                .filter(p -> p.getType() == MsgPartType.TEXT)
                .map(MessagePart::getText)
                .findFirst()
                .orElse("");

        assertThat(text).as("assistant text reply should not be empty").isNotEmpty();
        assertThat(text).as("reply should contain '2'").contains("2");
        System.out.println("[CP3a] Single turn reply: " + text);
    }

    @Test
    @Order(3)
    void shouldSupportMultiTurnConversation() {
        LlmApiTestSupport.assumeLlmApiKeyPresent();
        assertThat(sessionId).as("session must be created first").isNotNull();

        ChatMessage response = promptService.prompt(
                sessionId, "刚才的答案是多少？只输出数字和简短说明。", "ask", null);

        assertThat(response).as("response should not be null").isNotNull();

        String text = response.getParts().stream()
                .filter(p -> p.getType() == MsgPartType.TEXT)
                .map(MessagePart::getText)
                .findFirst()
                .orElse("");

        assertThat(text).as("assistant text reply should not be empty").isNotEmpty();
        assertThat(text.toLowerCase()).as("multiturn reply should reference '2'").contains("2");
        System.out.println("[CP3a] Multi-turn reply: " + text);
    }

    @Test
    @Order(4)
    @Disabled("依赖 LLM API 连通性 — 前置测试可能因 API 不可用而未产生消息")
    void messagesShouldBePersisted() {
        assertThat(sessionId).as("session must be created first").isNotNull();

        List<ChatMessage> msgs = messageService.getMessages(sessionId);

        assertThat(msgs).as("messages should be persisted in cache")
                .isNotNull()
                .hasSizeGreaterThanOrEqualTo(4); // 2 user + 2 assistant

        System.out.println("[CP3a] Persisted " + msgs.size() + " messages for session " + sessionId);
    }

    @AfterAll
    void cleanup() {
        if (sessionId != null) {
            try {
                sessionService.delete(sessionId);
                System.out.println("[CP3a] Cleaned up session: " + sessionId);
            } catch (Exception e) {
                System.out.println("[CP3a] Cleanup failed (non-critical): " + e.getMessage());
            }
        }
    }
}