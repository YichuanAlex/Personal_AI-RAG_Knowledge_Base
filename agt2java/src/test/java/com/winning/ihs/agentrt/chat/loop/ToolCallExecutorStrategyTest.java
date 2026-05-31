package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ToolCallExecutorStrategyTest {

    @Test
    void keepsSerialTaskWithoutBackgroundFlag() {
        MessagePart part = taskPart(Map.of(
                "execution_mode", "serial"
        ));

        ToolCallExecutor.adaptTaskExecutionStrategy(part);

        assertThat(part.getState().getInput()).doesNotContainKey("run_in_background");
    }

    @Test
    void forcesBackgroundForParallelTask() {
        MessagePart part = taskPart(Map.of(
                "execution_mode", "parallel"
        ));

        ToolCallExecutor.adaptTaskExecutionStrategy(part);

        assertThat(part.getState().getInput()).containsEntry("run_in_background", true);
    }

    private static MessagePart taskPart(Map<String, Object> input) {
        Map<String, Object> mutable = new LinkedHashMap<>(input);
        return MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id("part_task")
                .sessionID("ses_test")
                .messageID("msg_test")
                .callID("call_test")
                .tool("task")
                .state(ToolState.running(mutable))
                .build();
    }
}
