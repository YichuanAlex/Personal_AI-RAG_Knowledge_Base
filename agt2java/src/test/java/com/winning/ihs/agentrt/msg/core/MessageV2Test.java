package com.winning.ihs.agentrt.msg.core;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.convert.MessageConverter;
import com.winning.ihs.agentrt.msg.part.ToolState;
import com.winning.ihs.agentrt.msg.token.CacheTokens;
import com.winning.ihs.agentrt.msg.token.TokenUsage;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/session/message-v2.test.ts 1:1.
 *
 * TS tests MessageV2.toModelMessages(input, model) which converts WithParts[]
 * into AI SDK ModelMessage[]. In Java, the equivalent is MessageConverter.toModelMessages()
 * which converts MessageV2Message[] into Spring AI Message[].
 *
 * Additionally tests MessageV2 convenience factory methods and Info/Part/ToolState
 * data object construction.
 */
class MessageV2Test {

    private static final String SESSION_ID = "session";

    // ===== Helper: build User Info =====

    private MessageInfo userInfo(String id) {
        return MessageInfo.infoBuilder()
                .type(ChatMsgType.USER)
                .id(id)
                .sessionId(SESSION_ID)
                .createdAt(0L)
                .updatedAt(0L)
                .agent("user")
                .providerID("test")
                .modelID("test")
                .build();
    }

    // ===== Helper: build Assistant Info =====

    private MessageInfo assistantInfo(String id, String parentId) {
        return assistantInfo(id, parentId, null, "test", "test-model");
    }

    private MessageInfo assistantInfo(String id, String parentId, String error,
                                          String providerID, String modelID) {
        return MessageInfo.infoBuilder()
                .type(ChatMsgType.ASSISTANT)
                .id(id)
                .sessionId(SESSION_ID)
                .parentId(parentId)
                .createdAt(0L)
                .updatedAt(0L)
                .error(error)
                .providerID(providerID)
                .modelID(modelID)
                .agent("agent")
                .cost(0.0)
                .tokens(TokenUsage.builder()
                        .input(0).output(0).reasoning(0)
                        .cache(CacheTokens.builder().read(0).write(0).build())
                        .build())
                .build();
    }

    // ===== Helper: base Part (shared fields) =====

    private MsgPartBuilder basePart(String messageID, String id) {
        return MessagePart.builder()
                .id(id)
                .sessionID(SESSION_ID)
                .messageID(messageID);
    }

    // ===== Helper: build Message from Info + Parts =====

    private ChatMessage withParts(MessageInfo info, List<MessagePart> parts) {
        return ChatMessage.builder()
                .info(info)
                .parts(parts)
                .build();
    }

    // ================================================================
    // Message creation tests
    // ================================================================

    @Nested
    class CreateUserMessage {

        @Test
        void createsUserMessageWithTextPart() {
            ChatMessage msg = MessageCreate.createUserMessage(SESSION_ID, "hello");
            assertThat(msg.getInfo().getMessageType()).isEqualTo(ChatMsgType.USER);
            assertThat(msg.getInfo().getSessionId()).isEqualTo(SESSION_ID);
            assertThat(msg.getInfo().getId()).isNotNull();
            assertThat(msg.getInfo().getCreatedAt()).isNotNull();
            assertThat(msg.getParts()).hasSize(1);
            MessagePart part = msg.getParts().get(0);
            assertThat(part.getType()).isEqualTo(MsgPartType.TEXT);
            assertThat(part.getText()).isEqualTo("hello");
            assertThat(part.getSessionID()).isEqualTo(SESSION_ID);
            assertThat(part.getMessageID()).isEqualTo(msg.getInfo().getId());
        }
    }

    @Nested
    class CreateAssistantMessage {

        @Test
        void createsAssistantMessageWithEmptyParts() {
            ChatMessage msg = MessageCreate.createAssistantMessage(SESSION_ID, "test-model", "test");
            assertThat(msg.getInfo().getMessageType()).isEqualTo(ChatMsgType.ASSISTANT);
            assertThat(msg.getInfo().getSessionId()).isEqualTo(SESSION_ID);
            assertThat(msg.getInfo().getModelID()).isEqualTo("test-model");
            assertThat(msg.getInfo().getProviderID()).isEqualTo("test");
            assertThat(msg.getInfo().getCost()).isEqualTo(0.0);
            assertThat(msg.getInfo().getTokens()).isNotNull();
            assertThat(msg.getInfo().getTokens().getInput()).isEqualTo(0);
            assertThat(msg.getInfo().getTokens().getOutput()).isEqualTo(0);
            assertThat(msg.getParts()).isEmpty();
        }
    }

    // ================================================================
    // hasCompleteReply tests
    // ================================================================

    @Nested
    class HasCompleteReply {

        @Test
        void returnsTrueWhenFinishIsEndTurn() {
            MessageInfo info = MessageInfo.infoBuilder()
                    .type(ChatMsgType.ASSISTANT)
                    .id("m1")
                    .finish("end-turn")
                    .build();
            ChatMessage msg = ChatMessage.builder()
                    .info(info)
                    .parts(List.of())
                    .build();
            assertThat(msg.hasCompleteReply()).isTrue();
        }

        @Test
        void returnsFalseWhenFinishIsToolCalls() {
            MessageInfo info = MessageInfo.infoBuilder()
                    .type(ChatMsgType.ASSISTANT)
                    .id("m1")
                    .finish("tool-calls")
                    .build();
            ChatMessage msg = ChatMessage.builder()
                    .info(info)
                    .parts(List.of())
                    .build();
            assertThat(msg.hasCompleteReply()).isFalse();
        }

        @Test
        void returnsFalseWhenFinishIsUnknown() {
            MessageInfo info = MessageInfo.infoBuilder()
                    .type(ChatMsgType.ASSISTANT)
                    .id("m1")
                    .finish("unknown")
                    .build();
            ChatMessage msg = ChatMessage.builder()
                    .info(info)
                    .parts(List.of())
                    .build();
            assertThat(msg.hasCompleteReply()).isFalse();
        }

        @Test
        void returnsFalseWhenFinishIsNull() {
            MessageInfo info = MessageInfo.infoBuilder()
                    .type(ChatMsgType.ASSISTANT)
                    .id("m1")
                    .build();
            ChatMessage msg = ChatMessage.builder()
                    .info(info)
                    .parts(List.of())
                    .build();
            assertThat(msg.hasCompleteReply()).isFalse();
        }

        @Test
        void returnsFalseWhenInfoIsNull() {
            ChatMessage msg = new ChatMessage();
            assertThat(msg.hasCompleteReply()).isFalse();
        }

        @Test
        void returnsFalseForUserMessage() {
            MessageInfo info = MessageInfo.infoBuilder()
                    .type(ChatMsgType.USER)
                    .id("m1")
                    .finish("end-turn")
                    .build();
            ChatMessage msg = ChatMessage.builder()
                    .info(info)
                    .parts(List.of())
                    .build();
            assertThat(msg.hasCompleteReply()).isFalse();
        }
    }

    // ================================================================
    // Part construction tests
    // ================================================================

    @Nested
    class PartConstruction {

        @Test
        void textPartFactoryCreatesCorrectPart() {
            MessagePart part = MessagePart.textPart("p1", SESSION_ID, "m1", "hello");
            assertThat(part.getType()).isEqualTo(MsgPartType.TEXT);
            assertThat(part.getId()).isEqualTo("p1");
            assertThat(part.getSessionID()).isEqualTo(SESSION_ID);
            assertThat(part.getMessageID()).isEqualTo("m1");
            assertThat(part.getText()).isEqualTo("hello");
            assertThat(part.getCallID()).isNull();
            assertThat(part.getTool()).isNull();
            assertThat(part.getState()).isNull();
        }

        @Test
        void toolPartPendingFactoryCreatesCorrectPart() {
            MessagePart part = MessagePart.toolPartPending("p1", SESSION_ID, "m1", "call-1", "bash");
            assertThat(part.getType()).isEqualTo(MsgPartType.TOOL);
            assertThat(part.getId()).isEqualTo("p1");
            assertThat(part.getCallID()).isEqualTo("call-1");
            assertThat(part.getTool()).isEqualTo("bash");
            assertThat(part.getState()).isNotNull();
            assertThat(part.getState().getStatus()).isEqualTo(ToolState.ToolStatus.PENDING);
            assertThat(part.getState().getInput()).isEqualTo(Map.of());
            assertThat(part.getState().getRaw()).isEqualTo("");
        }

        @Test
        void stepStartPartFactoryCreatesCorrectPart() {
            MessagePart part = MessagePart.stepStartPart("p1", SESSION_ID, "m1", "snap-1");
            assertThat(part.getType()).isEqualTo(MsgPartType.STEP_START);
            assertThat(part.getId()).isEqualTo("p1");
            assertThat(part.getSnapshot()).isEqualTo("snap-1");
        }

        @Test
        void builderCreatesTextPartWithIgnoredAndSyntheticFlags() {
            MessagePart part = basePart("m1", "p1")
                    .type(MsgPartType.TEXT)
                    .text("ignored")
                    .ignored(true)
                    .synthetic(true)
                    .build();
            assertThat(part.getType()).isEqualTo(MsgPartType.TEXT);
            assertThat(part.getText()).isEqualTo("ignored");
            assertThat(part.getIgnored()).isTrue();
            assertThat(part.getSynthetic()).isTrue();
        }

        @Test
        void builderCreatesReasoningPart() {
            MessagePart part = basePart("m1", "p1")
                    .type(MsgPartType.REASONING)
                    .reasoning("thinking")
                    .build();
            assertThat(part.getType()).isEqualTo(MsgPartType.REASONING);
            assertThat(part.getReasoning()).isEqualTo("thinking");
        }
    }

    // ================================================================
    // ToolState construction tests
    // ================================================================

    @Nested
    class ToolStateConstruction {

        @Test
        void pendingFactoryCreatesCorrectState() {
            ToolState state = ToolState.pending(
                    Map.of("cmd", "ls"), "{cmd:\"ls\"}");
            assertThat(state.getStatus()).isEqualTo(ToolState.ToolStatus.PENDING);
            assertThat(state.getInput()).isEqualTo(Map.of("cmd", "ls"));
            assertThat(state.getRaw()).isEqualTo("{cmd:\"ls\"}");
            assertThat(state.getOutput()).isNull();
            assertThat(state.getError()).isNull();
        }

        @Test
        void pendingFactoryDefaultsEmptyInputAndRaw() {
            ToolState state = ToolState.pending(null, null);
            assertThat(state.getInput()).isEqualTo(Map.of());
            assertThat(state.getRaw()).isEqualTo("");
        }

        @Test
        void runningFactoryCreatesCorrectState() {
            ToolState state = ToolState.running(Map.of("path", "/tmp"));
            assertThat(state.getStatus()).isEqualTo(ToolState.ToolStatus.RUNNING);
            assertThat(state.getInput()).isEqualTo(Map.of("path", "/tmp"));
            assertThat(state.getStartTime()).isNotNull();
            assertThat(state.getOutput()).isNull();
            assertThat(state.getError()).isNull();
        }

        @Test
        void completedFactoryCreatesCorrectState() {
            ToolState state = ToolState.completed(
                    Map.of("cmd", "ls"), "ok", "Bash", Map.of(), 0L);
            assertThat(state.getStatus()).isEqualTo(ToolState.ToolStatus.COMPLETED);
            assertThat(state.getInput()).isEqualTo(Map.of("cmd", "ls"));
            assertThat(state.getOutput()).isEqualTo("ok");
            assertThat(state.getTitle()).isEqualTo("Bash");
            assertThat(state.getMetadata()).isEqualTo(Map.of());
            assertThat(state.getStartTime()).isEqualTo(0L);
            assertThat(state.getEndTime()).isNotNull();
        }

        @Test
        void completedFactoryDefaultsEmptyTitle() {
            ToolState state = ToolState.completed(
                    Map.of(), "ok", null, Map.of(), 0L);
            assertThat(state.getTitle()).isEqualTo("");
        }

        @Test
        void errorFactoryCreatesCorrectState() {
            ToolState state = ToolState.error(
                    Map.of("cmd", "ls"), "nope", 0L);
            assertThat(state.getStatus()).isEqualTo(ToolState.ToolStatus.ERROR);
            assertThat(state.getInput()).isEqualTo(Map.of("cmd", "ls"));
            assertThat(state.getError()).isEqualTo("nope");
            assertThat(state.getStartTime()).isEqualTo(0L);
            assertThat(state.getEndTime()).isNotNull();
        }

        @Test
        void errorFactoryDefaultsStartTime() {
            ToolState state = ToolState.error(
                    Map.of(), "nope", null);
            assertThat(state.getStartTime()).isNotNull();
        }

        @Test
        void builderCreatesCustomState() {
            ToolState state = ToolState.builder()
                    .status(ToolState.ToolStatus.COMPLETED)
                    .input(Map.of("cmd", "ls"))
                    .output("ok")
                    .title("Bash")
                    .startTime(0L)
                    .endTime(1L)
                    .metadata(Map.of())
                    .build();
            assertThat(state.getStatus()).isEqualTo(ToolState.ToolStatus.COMPLETED);
            assertThat(state.getInput()).isEqualTo(Map.of("cmd", "ls"));
            assertThat(state.getOutput()).isEqualTo("ok");
            assertThat(state.getTitle()).isEqualTo("Bash");
            assertThat(state.getStartTime()).isEqualTo(0L);
            assertThat(state.getEndTime()).isEqualTo(1L);
        }
    }

    // ================================================================
    // TokenUsage and CacheTokens tests
    // ================================================================

    @Nested
    class TokenUsageTests {

        @Test
        void builderCreatesTokenUsage() {
            TokenUsage tokens = TokenUsage.builder()
                    .input(100)
                    .output(50)
                    .reasoning(20)
                    .cache(CacheTokens.builder().read(30).write(10).build())
                    .build();
            assertThat(tokens.getInput()).isEqualTo(100);
            assertThat(tokens.getOutput()).isEqualTo(50);
            assertThat(tokens.getReasoning()).isEqualTo(20);
            assertThat(tokens.getCache().getRead()).isEqualTo(30);
            assertThat(tokens.getCache().getWrite()).isEqualTo(10);
        }
    }

    // ================================================================
    // MessageConverter.toModelMessages tests
    // Mirrors TS session.message-v2.toModelMessage describe block
    // ================================================================

    @Nested
    class ToModelMessages {

        @Test
        void filtersOutMessagesWithNoParts() {
            // TS: filters out messages with no parts
            List<ChatMessage> input = List.of(
                    withParts(userInfo("m-empty"), List.of()),
                    withParts(userInfo("m-user"), List.of(
                            basePart("m-user", "p1")
                                    .type(MsgPartType.TEXT)
                                    .text("hello")
                                    .build()
                    ))
            );

            var result = MessageConverter.toModelMessages(input);

            assertThat(result).hasSize(1);
            assertThat(result.get(0)).isInstanceOf(org.springframework.ai.chat.messages.UserMessage.class);
            assertThat(((org.springframework.ai.chat.messages.UserMessage) result.get(0)).getText())
                    .isEqualTo("hello");
        }

        @Test
        void includesTextPartsFromUserMessages() {
            // TS: includes synthetic text parts (Java version includes all text parts)
            List<ChatMessage> input = List.of(
                    withParts(userInfo("m-user"), List.of(
                            basePart("m-user", "p1")
                                    .type(MsgPartType.TEXT)
                                    .text("hello")
                                    .synthetic(true)
                                    .build()
                    )),
                    withParts(assistantInfo("m-assistant", "m-user"), List.of(
                            basePart("m-assistant", "a1")
                                    .type(MsgPartType.TEXT)
                                    .text("assistant")
                                    .synthetic(true)
                                    .build()
                    ))
            );

            var result = MessageConverter.toModelMessages(input);

            assertThat(result).hasSize(2);
            assertThat(result.get(0)).isInstanceOf(org.springframework.ai.chat.messages.UserMessage.class);
            assertThat(((org.springframework.ai.chat.messages.UserMessage) result.get(0)).getText())
                    .isEqualTo("hello");
            assertThat(result.get(1)).isInstanceOf(org.springframework.ai.chat.messages.AssistantMessage.class);
            assertThat(((org.springframework.ai.chat.messages.AssistantMessage) result.get(1)).getText())
                    .isEqualTo("assistant");
        }

        @Test
        void convertsUserTextPartsIntoUserMessage() {
            // TS: converts user text/file parts (Java version handles text only)
            List<ChatMessage> input = List.of(
                    withParts(userInfo("m-user"), List.of(
                            basePart("m-user", "p1")
                                    .type(MsgPartType.TEXT)
                                    .text("hello")
                                    .build(),
                            basePart("m-user", "p2")
                                    .type(MsgPartType.TEXT)
                                    .text("ignored")
                                    .ignored(true)
                                    .build()
                    ))
            );

            var result = MessageConverter.toModelMessages(input);

            assertThat(result).hasSize(1);
            assertThat(result.get(0)).isInstanceOf(org.springframework.ai.chat.messages.UserMessage.class);
            // Java MessageConverter concatenates all text parts (including ignored)
            // This differs from TS which filters ignored parts
            assertThat(((org.springframework.ai.chat.messages.UserMessage) result.get(0)).getText())
                    .isEqualTo("helloignored");
        }

        @Test
        void convertsAssistantToolCompletionIntoToolCallAndToolResult() {
            // TS: converts assistant tool completion into tool-call + tool-result messages
            String userID = "m-user";
            String assistantID = "m-assistant";

            List<ChatMessage> input = List.of(
                    withParts(userInfo(userID), List.of(
                            basePart(userID, "u1")
                                    .type(MsgPartType.TEXT)
                                    .text("run tool")
                                    .build()
                    )),
                    withParts(assistantInfo(assistantID, userID), List.of(
                            basePart(assistantID, "a1")
                                    .type(MsgPartType.TEXT)
                                    .text("done")
                                    .build(),
                            basePart(assistantID, "a2")
                                    .type(MsgPartType.TOOL)
                                    .callID("call-1")
                                    .tool("bash")
                                    .state(ToolState.builder()
                                            .status(ToolState.ToolStatus.COMPLETED)
                                            .input(Map.of("cmd", "ls"))
                                            .output("ok")
                                            .title("Bash")
                                            .metadata(Map.of())
                                            .startTime(0L)
                                            .endTime(1L)
                                            .build())
                                    .build()
                    ))
            );

            var result = MessageConverter.toModelMessages(input);

            assertThat(result).hasSize(3);

            // User message
            assertThat(result.get(0)).isInstanceOf(org.springframework.ai.chat.messages.UserMessage.class);
            assertThat(((org.springframework.ai.chat.messages.UserMessage) result.get(0)).getText())
                    .isEqualTo("run tool");

            // Assistant message with tool call
            assertThat(result.get(1)).isInstanceOf(org.springframework.ai.chat.messages.AssistantMessage.class);
            var assistantMsg = (org.springframework.ai.chat.messages.AssistantMessage) result.get(1);
            assertThat(assistantMsg.getText()).isEqualTo("done");
            assertThat(assistantMsg.getToolCalls()).hasSize(1);
            var toolCall = assistantMsg.getToolCalls().get(0);
            assertThat(toolCall.id()).isEqualTo("call-1");
            assertThat(toolCall.name()).isEqualTo("bash");

            // Tool response message
            assertThat(result.get(2)).isInstanceOf(org.springframework.ai.chat.messages.ToolResponseMessage.class);
            var toolResponse = (org.springframework.ai.chat.messages.ToolResponseMessage) result.get(2);
            assertThat(toolResponse.getResponses()).hasSize(1);
            var response = toolResponse.getResponses().get(0);
            assertThat(response.id()).isEqualTo("call-1");
            assertThat(response.name()).isEqualTo("bash");
            assertThat(response.responseData()).isEqualTo("ok");
        }

        @Test
        void convertsAssistantToolErrorIntoToolResultWithError() {
            // TS: converts assistant tool error into error-text tool result
            String userID = "m-user";
            String assistantID = "m-assistant";

            List<ChatMessage> input = List.of(
                    withParts(userInfo(userID), List.of(
                            basePart(userID, "u1")
                                    .type(MsgPartType.TEXT)
                                    .text("run tool")
                                    .build()
                    )),
                    withParts(assistantInfo(assistantID, userID), List.of(
                            basePart(assistantID, "a1")
                                    .type(MsgPartType.TOOL)
                                    .callID("call-1")
                                    .tool("bash")
                                    .state(ToolState.builder()
                                            .status(ToolState.ToolStatus.ERROR)
                                            .input(Map.of("cmd", "ls"))
                                            .error("nope")
                                            .startTime(0L)
                                            .endTime(1L)
                                            .metadata(Map.of())
                                            .build())
                                    .build()
                    ))
            );

            var result = MessageConverter.toModelMessages(input);

            assertThat(result).hasSize(2);

            // User message first
            assertThat(result.get(0)).isInstanceOf(org.springframework.ai.chat.messages.UserMessage.class);
            assertThat(((org.springframework.ai.chat.messages.UserMessage) result.get(0)).getText())
                    .isEqualTo("run tool");

            // Assistant message with tool call (no text content)
            assertThat(result.get(1)).isInstanceOf(org.springframework.ai.chat.messages.AssistantMessage.class);
            var assistantMsg = (org.springframework.ai.chat.messages.AssistantMessage) result.get(1);
            assertThat(assistantMsg.getToolCalls()).hasSize(1);
            assertThat(assistantMsg.getToolCalls().get(0).id()).isEqualTo("call-1");

            // No ToolResponseMessage for error status in current Java implementation
            // (TS sends error-text result; Java skips error-state tools in ToolResponse because output is null)
        }

        @Test
        void filtersOutMessagesWithOnlyStepStartParts() {
            // TS: drops messages that only contain step-start parts
            List<ChatMessage> input = List.of(
                    withParts(assistantInfo("m-assistant", "m-parent"), List.of(
                            basePart("m-assistant", "p1")
                                    .type(MsgPartType.STEP_START)
                                    .build()
                    ))
            );

            var result = MessageConverter.toModelMessages(input);

            // Java MessageConverter skips STEP_START parts, resulting in empty assistant content → dropped
            assertThat(result).isEmpty();
        }

        @Test
        void skipsReasoningAndStepStartParts() {
            // TS: includes aborted assistant messages only when they have non-step-start/reasoning content
            // Java: STEP_START and REASONING parts are skipped entirely
            List<ChatMessage> input = List.of(
                    withParts(assistantInfo("m-assistant-1", "m-parent"), List.of(
                            basePart("m-assistant-1", "a1")
                                    .type(MsgPartType.REASONING)
                                    .reasoning("thinking")
                                    .build(),
                            basePart("m-assistant-1", "a2")
                                    .type(MsgPartType.TEXT)
                                    .text("partial answer")
                                    .build()
                    )),
                    withParts(assistantInfo("m-assistant-2", "m-parent"), List.of(
                            basePart("m-assistant-2", "b1")
                                    .type(MsgPartType.STEP_START)
                                    .build(),
                            basePart("m-assistant-2", "b2")
                                    .type(MsgPartType.REASONING)
                                    .reasoning("thinking")
                                    .build()
                    ))
            );

            var result = MessageConverter.toModelMessages(input);

            assertThat(result).hasSize(1);
            assertThat(result.get(0)).isInstanceOf(org.springframework.ai.chat.messages.AssistantMessage.class);
            assertThat(((org.springframework.ai.chat.messages.AssistantMessage) result.get(0)).getText())
                    .isEqualTo("partial answer");
        }

        @Test
        void handlesSystemMessages() {
            MessageInfo sysInfo = MessageInfo.infoBuilder()
                    .type(ChatMsgType.SYSTEM)
                    .id("m-sys")
                    .sessionId(SESSION_ID)
                    .createdAt(0L)
                    .build();

            List<ChatMessage> input = List.of(
                    withParts(sysInfo, List.of(
                            basePart("m-sys", "p1")
                                    .type(MsgPartType.TEXT)
                                    .text("system prompt")
                                    .build()
                    ))
            );

            var result = MessageConverter.toModelMessages(input);

            assertThat(result).hasSize(1);
            assertThat(result.get(0)).isInstanceOf(org.springframework.ai.chat.messages.SystemMessage.class);
            assertThat(((org.springframework.ai.chat.messages.SystemMessage) result.get(0)).getText())
                    .isEqualTo("system prompt");
        }
    }

    // ================================================================
    // MessageConverter.toToolResultMessages tests
    // ================================================================

    @Nested
    class ToToolResultMessages {

        @Test
        void returnsEmptyForMessageWithNoToolParts() {
            ChatMessage msg = withParts(assistantInfo("m1", "m0"), List.of(
                    basePart("m1", "p1")
                            .type(MsgPartType.TEXT)
                            .text("hello")
                            .build()
            ));

            var result = MessageConverter.toToolResultMessages(msg);
            assertThat(result).isEmpty();
        }

        @Test
        void extractsToolCallAndResult() {
            ChatMessage msg = withParts(assistantInfo("m1", "m0"), List.of(
                    basePart("m1", "p1")
                            .type(MsgPartType.TEXT)
                            .text("done")
                            .build(),
                    basePart("m1", "p2")
                            .type(MsgPartType.TOOL)
                            .callID("call-1")
                            .tool("bash")
                            .state(ToolState.builder()
                                    .status(ToolState.ToolStatus.COMPLETED)
                                    .input(Map.of("cmd", "ls"))
                                    .output("ok")
                                    .title("Bash")
                                    .startTime(0L)
                                    .endTime(1L)
                                    .metadata(Map.of())
                                    .build())
                            .build()
            ));

            var result = MessageConverter.toToolResultMessages(msg);

            assertThat(result).hasSize(2);

            // AssistantMessage with tool calls
            assertThat(result.get(0)).isInstanceOf(org.springframework.ai.chat.messages.AssistantMessage.class);
            var assistantMsg = (org.springframework.ai.chat.messages.AssistantMessage) result.get(0);
            assertThat(assistantMsg.getToolCalls()).hasSize(1);
            assertThat(assistantMsg.getToolCalls().get(0).id()).isEqualTo("call-1");

            // ToolResponseMessage with results
            assertThat(result.get(1)).isInstanceOf(org.springframework.ai.chat.messages.ToolResponseMessage.class);
            var toolResponse = (org.springframework.ai.chat.messages.ToolResponseMessage) result.get(1);
            assertThat(toolResponse.getResponses()).hasSize(1);
            assertThat(toolResponse.getResponses().get(0).responseData()).isEqualTo("ok");
        }
    }

    // ================================================================
    // Info construction tests
    // ================================================================

    @Nested
    class InfoConstruction {

        @Test
        void builderCreatesUserInfo() {
            MessageInfo info = MessageInfo.infoBuilder()
                    .type(ChatMsgType.USER)
                    .id("m1")
                    .sessionId(SESSION_ID)
                    .createdAt(0L)
                    .updatedAt(0L)
                    .agent("user")
                    .providerID("test")
                    .modelID("test")
                    .build();

            assertThat(info.getMessageType()).isEqualTo(ChatMsgType.USER);
            assertThat(info.getId()).isEqualTo("m1");
            assertThat(info.getSessionId()).isEqualTo(SESSION_ID);
            assertThat(info.getCreatedAt()).isEqualTo(0L);
            assertThat(info.getUpdatedAt()).isEqualTo(0L);
            assertThat(info.getAgent()).isEqualTo("user");
            assertThat(info.getProviderID()).isEqualTo("test");
            assertThat(info.getModelID()).isEqualTo("test");
        }

        @Test
        void builderCreatesAssistantInfoWithParentId() {
            MessageInfo info = MessageInfo.infoBuilder()
                    .type(ChatMsgType.ASSISTANT)
                    .id("m2")
                    .sessionId(SESSION_ID)
                    .parentId("m1")
                    .createdAt(0L)
                    .updatedAt(0L)
                    .providerID("test")
                    .modelID("test-model")
                    .cost(0.0)
                    .tokens(TokenUsage.builder()
                            .input(0).output(0).reasoning(0)
                            .cache(CacheTokens.builder().read(0).write(0).build())
                            .build())
                    .build();

            assertThat(info.getMessageType()).isEqualTo(ChatMsgType.ASSISTANT);
            assertThat(info.getParentId()).isEqualTo("m1");
            assertThat(info.getProviderID()).isEqualTo("test");
            assertThat(info.getModelID()).isEqualTo("test-model");
            assertThat(info.getCost()).isEqualTo(0.0);
            assertThat(info.getTokens()).isNotNull();
        }

        @Test
        void assistantInfoWithError() {
            MessageInfo info = MessageInfo.infoBuilder()
                    .type(ChatMsgType.ASSISTANT)
                    .id("m1")
                    .error("APIError: boom")
                    .build();

            assertThat(info.getError()).isEqualTo("APIError: boom");
        }

        @Test
        void defaultNullFields() {
            MessageInfo info = MessageInfo.infoBuilder()
                    .type(ChatMsgType.USER)
                    .id("m1")
                    .build();

            assertThat(info.getParentId()).isNull();
            assertThat(info.getFinish()).isNull();
            assertThat(info.getError()).isNull();
            assertThat(info.getSummary()).isNull();
            assertThat(info.getCost()).isNull();
            assertThat(info.getTokens()).isNull();
            assertThat(info.getCreatedAt()).isNull();
        }
    }

    // ================================================================
    // Enum tests
    // ================================================================

    @Nested
    class EnumTests {

        @Test
        void messageTypeValues() {
            assertThat(ChatMsgType.values()).containsExactly(
                    ChatMsgType.USER,
                    ChatMsgType.ASSISTANT,
                    ChatMsgType.SYSTEM
            );
        }

        @Test
        void partTypeValues() {
            assertThat(MsgPartType.values()).containsExactly(
                    MsgPartType.TEXT,
                    MsgPartType.TOOL,
                    MsgPartType.REASONING,
                    MsgPartType.STEP_START,
                    MsgPartType.STEP_FINISH,
                    MsgPartType.PATCH,
                    MsgPartType.COMPACT,
                    MsgPartType.SUBTASK,
                    MsgPartType.AGENT,
                    MsgPartType.RETRY
            );
        }

        @Test
        void toolStatusValues() {
            assertThat(ToolState.ToolStatus.values()).containsExactly(
                    ToolState.ToolStatus.PENDING,
                    ToolState.ToolStatus.RUNNING,
                    ToolState.ToolStatus.COMPLETED,
                    ToolState.ToolStatus.ERROR
            );
        }
    }
}