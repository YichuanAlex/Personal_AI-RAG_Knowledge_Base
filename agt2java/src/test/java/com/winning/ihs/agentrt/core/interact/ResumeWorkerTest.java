package com.winning.ihs.agentrt.core.interact;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.chat.core.PromptService;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class ResumeWorkerTest {

    private MessageService originalMessageService;
    private PromptService originalPromptService;
    private InteractService originalInteractService;
    private GlobalBus originalGlobalBus;

    @AfterEach
    @SuppressWarnings("unused")
    void restoreStatics() {
        MessageService.INSTANCE = originalMessageService;
        PromptService.INSTANCE = originalPromptService;
        InteractService.INSTANCE = originalInteractService;
        GlobalBus.INSTANCE = originalGlobalBus;
    }

    @Test
    void fallsBackToPersistentMessageWhenCacheMissed() {
        originalMessageService = MessageService.INSTANCE;
        originalPromptService = PromptService.INSTANCE;
        originalGlobalBus = GlobalBus.INSTANCE;

        MessageService messageService = mock(MessageService.class);
        PromptService promptService = mock(PromptService.class);
        GlobalBus globalBus = mock(GlobalBus.class);
        MessageService.INSTANCE = messageService;
        PromptService.INSTANCE = promptService;
        GlobalBus.INSTANCE = globalBus;

        InteractRequest req = InteractRequest.create(
                "ses_resume",
                "surface",
                Map.of("formId", "2.团队排期选择"),
                new InteractRequest.ToolContext("msg_resume", "call_resume"),
                "team_schedule_confirm"
        );
        req.setReplyData(Map.of(
                "__actionDesc", List.of("submitted"),
                "__success", List.of("true"),
                "__message", "已成功将会诊申请状态改为待排期"
        ));

        MessagePart waitingToolPart = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_resume")
                .messageID("msg_resume")
                .sessionID("ses_resume")
                .callID("call_resume")
                .tool("await_surface")
                .state(ToolState.completed(
                        Map.of("surfaceId", "2.团队排期选择"),
                        "Waiting for user to complete the form...",
                        "Waiting for response: 排期安排",
                        Map.of("requestID", req.getRequestID()),
                        System.currentTimeMillis()
                ))
                .build();

        ChatMessage persistedMessage = new ChatMessage(
                MessageInfo.builder()
                        .id("msg_resume")
                        .sessionId("ses_resume")
                        .type(MessageInfo.MessageType.ASSISTANT)
                        .createdAt(System.currentTimeMillis())
                        .updatedAt(System.currentTimeMillis())
                        .build(),
                List.of(waitingToolPart)
        );

        when(messageService.getMessages("ses_resume")).thenReturn(List.of());
        when(messageService.getMessageById("ses_resume", "msg_resume")).thenReturn(persistedMessage);

        ResumeWorker.enqueue(req, "replied");

        verify(messageService).getMessageById("ses_resume", "msg_resume");

        ArgumentCaptor<MessagePart> partCaptor = ArgumentCaptor.forClass(MessagePart.class);
        verify(messageService).updatePart(partCaptor.capture());
        MessagePart updatedPart = partCaptor.getValue();
        assertThat(updatedPart.getState()).isNotNull();
        assertThat(updatedPart.getState().getOutput()).contains("User has responded");
        assertThat(updatedPart.getState().getOutput()).contains("__message=\"已成功将会诊申请状态改为待排期\"");
        verify(globalBus).broadcast(eq("message.part.updated"), anyMap());

        verify(promptService).mainLoopPublic("ses_resume");
    }

    @Test
    void fallsBackByRequestIdWhenToolContextMismatch() {
        originalMessageService = MessageService.INSTANCE;
        originalPromptService = PromptService.INSTANCE;

        MessageService messageService = mock(MessageService.class);
        PromptService promptService = mock(PromptService.class);
        MessageService.INSTANCE = messageService;
        PromptService.INSTANCE = promptService;

        InteractRequest req = InteractRequest.create(
                "ses_resume_reqid",
                "surface",
                Map.of("formId", "2.团队排期选择"),
                new InteractRequest.ToolContext("msg_wrong", "call_wrong"),
                "team_schedule_confirm"
        );
        req.setReplyData(Map.of(
                "__actionDesc", List.of("submitted"),
                "__success", List.of("true"),
                "__message", "通过 requestID 回查成功"
        ));

        MessagePart waitingToolPart = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_reqid")
                .messageID("msg_real")
                .sessionID("ses_resume_reqid")
                .callID("call_real")
                .tool("await_surface")
                .state(ToolState.completed(
                        Map.of("surfaceId", "2.团队排期选择"),
                        "Waiting for user to complete the form...",
                        "Waiting for response: 排期安排",
                        Map.of("requestID", req.getRequestID()),
                        System.currentTimeMillis()
                ))
                .build();

        ChatMessage persistedMessage = new ChatMessage(
                MessageInfo.builder()
                        .id("msg_real")
                        .sessionId("ses_resume_reqid")
                        .type(MessageInfo.MessageType.ASSISTANT)
                        .createdAt(System.currentTimeMillis())
                        .updatedAt(System.currentTimeMillis())
                        .build(),
                List.of(waitingToolPart)
        );

        when(messageService.getMessages("ses_resume_reqid")).thenReturn(List.of());
        when(messageService.getMessageById("ses_resume_reqid", "msg_wrong")).thenReturn(null);
        when(messageService.getMessagesFromDb("ses_resume_reqid")).thenReturn(List.of(persistedMessage));

        ResumeWorker.enqueue(req, "replied");

        verify(messageService).getMessagesFromDb("ses_resume_reqid");
        ArgumentCaptor<MessagePart> partCaptor = ArgumentCaptor.forClass(MessagePart.class);
        verify(messageService).updatePart(partCaptor.capture());
        MessagePart updatedPart = partCaptor.getValue();
        assertThat(updatedPart.getId()).isEqualTo("part_reqid");
        assertThat(updatedPart.getState().getOutput()).contains("User has responded");
        assertThat(updatedPart.getState().getOutput()).contains("通过 requestID 回查成功");
        verify(promptService).mainLoopPublic("ses_resume_reqid");
    }

    @Test
    void repairsAwaitSurfaceWaitingOutputByRequestIdOnRead() throws Exception {
        originalMessageService = MessageService.INSTANCE;
        originalPromptService = PromptService.INSTANCE;
        originalInteractService = InteractService.INSTANCE;

        MessageService messageService = mock(MessageService.class);
        MessageService.INSTANCE = messageService;

        InteractStore interactStore = mock(InteractStore.class);
        InteractService interactService = new InteractService();
        java.lang.reflect.Field storeField = InteractService.class.getDeclaredField("store");
        storeField.setAccessible(true);
        storeField.set(interactService, interactStore);

        InteractRequest replied = InteractRequest.create(
                "ses_fix",
                "surface",
                Map.of("formId", "2.团队排期选择"),
                new InteractRequest.ToolContext("msg_fix", "call_fix"),
                "team_schedule"
        );
        replied.setStatus("replied");
        replied.setReplyData(Map.of(
                "__actionDesc", List.of("submitted"),
                "__success", List.of("true"),
                "__message", List.of("排期已确认")
        ));

        MessagePart stalePart = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_fix")
                .messageID("msg_fix")
                .sessionID("ses_fix")
                .callID("call_fix")
                .tool("await_surface")
                .state(ToolState.completed(
                        Map.of("surfaceId", "2.团队排期选择"),
                        "Waiting for user to complete the form...",
                        "Waiting for response: 团队排期",
                        Map.of("requestID", replied.getRequestID()),
                        System.currentTimeMillis()
                ))
                .build();

        when(interactStore.get(replied.getRequestID())).thenReturn(replied);

        boolean repaired = ResumeWorker.tryRepairCompletedAwaitSurfacePart(stalePart, "ses_fix");

        assertThat(repaired).isTrue();
        assertThat(stalePart.getState().getOutput()).contains("User has responded");
        assertThat(stalePart.getState().getOutput()).contains("排期已确认");
        verify(messageService).updatePart(stalePart);
    }
}
