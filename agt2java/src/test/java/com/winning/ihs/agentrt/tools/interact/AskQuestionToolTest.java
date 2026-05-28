package com.winning.ihs.agentrt.tools.interact;

import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import com.winning.ihs.agentrt.core.interact.FileInteractStore;
import com.winning.ihs.agentrt.core.interact.InteractRequest;
import com.winning.ihs.agentrt.core.interact.InteractService;
import com.winning.ihs.agentrt.core.interact.QuestionInfo;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AskQuestionToolTest {

    private AskQuestionTool tool;
    private InteractService interactService;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        new GlobalBus();
        interactService = new InteractService();
        // Set up FileInteractStore for unit testing
        Field storeField = InteractService.class.getDeclaredField("store");
        storeField.setAccessible(true);
        storeField.set(interactService, new FileInteractStore(tempDir));

        ContextHolder.set(new InteractRequest.ToolContext());
        ContextHolder.setSessionID("test-session-123");

        tool = new AskQuestionTool();
    }

    @AfterEach
    void tearDown() {
        ContextHolder.set(null);
        ContextHolder.setSessionID(null);
    }

    @Nested
    class Execution {

        @Test
        void asksQuestionAndSuspends() {
            QuestionInfo q = new QuestionInfo();
            q.setQuestion("What is your name?");
            q.setType("choice");
            q.setHeader("User Info");
            Map<String, Object> result = tool.askQuestion(List.of(q), "User Info");

            assertThat(result).containsEntry("__suspend", true);
            assertThat((String) result.get("output")).contains("Waiting for user");
        }

        @Test
        void handlesNullQuestion() {
            Map<String, Object> result = tool.askQuestion(null, null);

            assertThat(result).containsEntry("__suspend", true);
        }

        @Test
        void handlesNullOptions() {
            QuestionInfo q = new QuestionInfo();
            q.setQuestion("Question?");
            q.setType("choice");
            Map<String, Object> result = tool.askQuestion(List.of(q), "Question Form");

            assertThat(result).containsEntry("__suspend", true);
        }

        @Test
        void questionIsPersistedInStore() {
            QuestionInfo q = new QuestionInfo();
            q.setQuestion("Favorite color?");
            q.setType("choice");
            tool.askQuestion(List.of(q), "Preferences");

            // Verify the request was stored (may have entries from other tests due to shared Storage)
            var requests = interactService.listBySession("test-session-123");
            assertThat(requests).isNotEmpty();
            assertThat(requests.stream().anyMatch(r -> "question".equals(r.getType()))).isTrue();
        }
    }

    @Nested
    class SessionIdFallback {

        @Test
        void usesUnknownWhenSessionIdNotSet() {
            ContextHolder.setSessionID(null);

            Map<String, Object> result = tool.askQuestion(null, null);

            assertThat(result).containsEntry("__suspend", true);
        }
    }
}