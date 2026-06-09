package com.winning.ihs.agentrt.core.provider;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import reactor.core.publisher.Flux;

import com.winning.ihs.agentrt.testsupport.LlmApiTestSupport;

import static org.assertj.core.api.Assertions.assertThat;

/**
    * LLM API connectivity verification test for CP2
    * Verifies that ChatModelFactory can create a ChatModel via DashScope's
    * OpenAI-compatible API and that glm-5.1 responds to a simple prompt
    * Note: ChatModelFactory is a static singleton (not a Spring bean), so
    * we access it via INSTANCE rather than @Autowired
 */
@SpringBootTest(classes = com.winning.ihs.agentrt.app.main.AgentRTApplication.class)
@ActiveProfiles("local")
class ChatModelConnectivityTest {

    @Test
    void shouldGetDefaultChatModel() {
        ChatModel model = ChatModelFactory.INSTANCE.getDefaultChatModel();
        assertThat(model).isNotNull();
    }

    @Test
    void shouldReturnDefaultModelId() {
        String modelId = ChatModelFactory.INSTANCE.getDefaultModelId();
        assertThat(modelId).isNotBlank();
        System.out.println("Default model ID: " + modelId);
    }

    @Test
    void shouldStreamSimplePrompt() {
        LlmApiTestSupport.assumeLlmApiKeyPresent();
        ChatModel model = ChatModelFactory.INSTANCE.getDefaultChatModel();
        Prompt prompt = new Prompt(new UserMessage(
                "Say 'hello world' in Chinese, only the translation, nothing else."));
        Flux<ChatResponse> flux = model.stream(prompt);

        StringBuilder sb = new StringBuilder();
        flux.doOnNext(r -> {
            if (r.getResult() != null && r.getResult().getOutput() != null) {
                String text = r.getResult().getOutput().getText();
                if (text != null) sb.append(text);
            }
        }).doOnError(e -> System.err.println("Stream error: " + e.getMessage()))
        .blockLast();

        String result = sb.toString();
        System.out.println("LLM response: " + result);
        assertThat(result).as("LLM should return non-empty text").isNotEmpty();
    }
}
