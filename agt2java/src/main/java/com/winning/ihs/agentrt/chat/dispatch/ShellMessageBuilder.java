package com.winning.ihs.agentrt.chat.dispatch;

import com.winning.ihs.agentrt.msg.part.ToolState;
import com.winning.ihs.agentrt.msg.token.TokenUsage;
import com.winning.ihs.agentrt.msg.token.CacheTokens;

import com.winning.ihs.agentrt.base.utils.Bus;
import com.winning.ihs.agentrt.base.utils.Identifier;
import com.winning.ihs.agentrt.core.agents.Agent;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.chat.resolve.ModelInfo;
import com.winning.ihs.agentrt.chat.resolve.LastModel;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.msg.schema.MessageSchema;

import java.util.Map;

import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

/**
    * Shell 消息构建器 — 创建 synthetic user message 和 assistant message skeleton
    * 从 PromptShell.java 提取：创建 synthetic user message 和 assistant 消息骨架的逻辑
 */
public class ShellMessageBuilder {

    /**
        * Shell 消息上下文 — 包含构建消息所需的所有信息
     */
    /** Shell 消息上下文 — 包含构建消息所需的所有信息 */

    /**
        * Shell 消息构建结果
     */
    /** Shell 消息构建结果 */

    /**
        * 构建 Shell 执行所需的 synthetic user message 和 assistant message skeleton
        * @param ctx   Shell 上下文
        * @param command Shell 命令
        * @return ShellMessage，含 user/assistant info 和 tool part
     */
    public static ShellMessage build(ShellContext ctx, String command) {
        String sessionID = ctx.sessionID;

        // Step 4: 创建 synthetic user message
        String userMsgId = Identifier.ascending("message");
        MessageInfo userMsgInfo = MessageInfo.infoBuilder()
                .type(ChatMsgType.USER)
                .id(userMsgId)
                .sessionId(sessionID)
                .createdAt(ctx.now)
                .updatedAt(ctx.now)
                .agent(ctx.agentName)
                .providerID(ctx.providerID)
                .modelID(ctx.modelID)
                .build();

        // Step 6: 发布 user message 更新事件
        MessageSchema.InfoEventPayload userPayload = new MessageSchema.InfoEventPayload();
        MessageInfo userPartInfo =
                MessageInfo.builder()
                        .type(MessageInfo.MessageType.USER)
                        .id(userMsgId)
                        .sessionId(sessionID)
                        .createdAt(ctx.now)
                        .updatedAt(ctx.now)
                        .agent(ctx.agentName)
                        .providerID(ctx.providerID)
                        .modelID(ctx.modelID)
                        .build();
        userPayload.info = userPartInfo;
        Bus.publish(MessageSchema.Updated, userPayload);

        // Step 7: 创建 assistant message skeleton
        String msgId = Identifier.ascending("message");
        MessageInfo msgInfo = MessageInfo.infoBuilder()
                .type(ChatMsgType.ASSISTANT)
                .id(msgId)
                .sessionId(sessionID)
                .parentId(userMsgId)
                .createdAt(ctx.now)
                .updatedAt(ctx.now)
                .agent(ctx.agentName)
                .providerID(ctx.providerID)
                .modelID(ctx.modelID)
                .cost(0.0)
                .tokens(TokenUsage.builder()
                        .input(0).output(0).reasoning(0)
                        .cache(CacheTokens.builder().read(0).write(0).build())
                        .build())
                .build();

        // Step 8: 创建 bash tool part
        String partId = Identifier.ascending("part");
        String callID = Identifier.ascending("pty");
        ToolState runningState = ToolState.running(
                Map.of("command", (Object) command));

        MessagePart toolPart = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id(partId)
                .sessionID(sessionID)
                .messageID(msgId)
                .callID(callID)
                .tool("bash")
                .state(runningState)
                .build();

        // Step 9: 发布 assistant message 更新事件
        MessageSchema.InfoEventPayload assistantPayload = new MessageSchema.InfoEventPayload();
        MessageInfo assistantPartInfo =
                MessageInfo.builder()
                        .type(MessageInfo.MessageType.ASSISTANT)
                        .id(msgId)
                        .sessionId(sessionID)
                        .parentId(userMsgId)
                        .createdAt(ctx.now)
                        .updatedAt(ctx.now)
                        .agent(ctx.agentName)
                        .providerID(ctx.providerID)
                        .modelID(ctx.modelID)
                        .cost(0.0)
                        .build();
        assistantPayload.info = assistantPartInfo;
        Bus.publish(MessageSchema.Updated, assistantPayload);

        return new ShellMessage(userMsgInfo, msgInfo, toolPart, userMsgId, callID);
    }

    /**
        * 解析 agent 和 model 信息 — 构建 ShellContext
     */
    public static ShellContext resolveContext(String sessionID, String inputAgent,
                                               String inputProviderID, String inputModelID,
                                               java.util.List<ChatMessage> messages) {
        AgentInfo agent = Agent.get(inputAgent);
        if (agent == null) {
            agent = Agent.defaultAgent();
        }
        String agentName = agent != null ? agent.getName() : "build";

        ModelInfo modelInfo;
        if (inputProviderID != null && inputModelID != null) {
            modelInfo = new ModelInfo(inputProviderID, inputModelID);
        } else if (agent != null && agent.getModel() != null) {
            modelInfo = new ModelInfo(
                    agent.getModel().getProviderID(),
                    agent.getModel().getModelID());
        } else {
            modelInfo = LastModel.lastModel(messages);
        }

        return new ShellContext(
                sessionID, agentName,
                modelInfo.getProviderID(), modelInfo.getModelID(),
                System.currentTimeMillis());
    }
}