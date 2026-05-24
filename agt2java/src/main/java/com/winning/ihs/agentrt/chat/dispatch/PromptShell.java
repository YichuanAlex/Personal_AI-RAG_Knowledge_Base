package com.winning.ihs.agentrt.chat.dispatch;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.msg.part.ToolState;

import com.winning.ihs.agentrt.chat.input.ShellInput;
import com.winning.ihs.agentrt.chat.state.PromptState;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.base.model.MessageInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessagePart;


/**
 * Prompt shell 执行 — 对应 TS session/prompt/run/PromptShell.ts 1:1。
 *
 * 消息构建已分离到 ShellMessageBuilder。
 */
public class PromptShell {

    private static final Logger log = LoggerFactory.getLogger(PromptShell.class);

    /** Shell 执行结果 — 对应 TS PromptShell 返回类型 { info, parts } */
    /** Shell 执行结果 — 对应 TS PromptShell 返回类型 { info, parts } */

    /**
     * 在会话上下文中执行 shell 命令 — 对应 TS PromptShell.shell(input)。
     *
     * @param input    ShellInput，含 sessionID、agent、command、model 信息
     * @param messages 已有会话消息（用于 LastModel 解析）
     * @return ShellResult，含 assistant message info 和 tool part
     * @throws IllegalStateException 如果会话忙
     */
    public static ShellResult promptShell(ShellInput input, List<ChatMessage> messages) {
        String sessionID = input.sessionID;
        log.info("shell", Map.of("sessionID", sessionID, "command", input.command));

        // Step 1: 获取会话互斥锁
        boolean acquired = PromptState.start(sessionID);
        if (!acquired) {
            throw new IllegalStateException("Session " + sessionID + " is already busy");
        }

        try {
            // Step 2-3: 解析 agent 和 model
            ShellContext ctx = ShellMessageBuilder.resolveContext(
                    sessionID, input.agent, input.providerID, input.modelID, messages);

            // Step 4-9: 构建 synthetic user message 和 assistant message skeleton
            ShellMessage shellMessage = ShellMessageBuilder.build(ctx, input.command);

            // Step 10: 执行 shell 命令
            String workingDir = Instance.directory(); // 获取工作目录
            String commandOutput = ShellRunner.run(input.command, workingDir); // 执行命令

            // Step 11: 更新 tool part 为 completed 状态
            ToolState runningState = shellMessage.toolPart.getState();
            runningState.setStatus(ToolState.ToolStatus.COMPLETED);
            runningState.setOutput(commandOutput);
            runningState.setEndTime(System.currentTimeMillis());

            shellMessage.assistantMsgInfo.setCompletedAt(System.currentTimeMillis());

            List<MessagePart> allParts = new ArrayList<>();
            allParts.add(shellMessage.toolPart);

            log.info("shell completed", Map.of("sessionID", sessionID));

            return new ShellResult(shellMessage.assistantMsgInfo, allParts);

        } finally {
            PromptState.cancel(sessionID);
        }
    }

    /** 便捷重载 */
    public static ShellResult promptShell(ShellInput input) {
        return promptShell(input, null);
    }
}