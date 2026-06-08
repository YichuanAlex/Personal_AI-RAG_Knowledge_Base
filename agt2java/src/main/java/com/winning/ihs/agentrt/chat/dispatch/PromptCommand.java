package com.winning.ihs.agentrt.chat.dispatch;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.winning.ihs.agentrt.base.utils.Bus;
import com.winning.ihs.agentrt.base.utils.BusEvent;
import com.winning.ihs.agentrt.base.utils.Identifier;
import com.winning.ihs.agentrt.chat.input.CommandInput;
import com.winning.ihs.agentrt.chat.input.PromptEntryInput;
import com.winning.ihs.agentrt.chat.resolve.LastModel;
import com.winning.ihs.agentrt.chat.resolve.ModelInfo;
import com.winning.ihs.agentrt.chat.resolve.ResolvePromptParts;
import com.winning.ihs.agentrt.core.agents.Agent;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.base.model.MessageInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

/**
    * Prompt 命令处理器 — 处理斜杠命令的完整生命周期
    * 流程：查找命令定义 → 解析参数 → 替换占位符 → 执行 shell 段 →
    * 解析模型/agent → 创建消息 → 委托给 PromptEntry
 */
public class PromptCommand {
    private static final Logger log = LoggerFactory.getLogger(PromptCommand.class);
    /** 命令执行事件定义 — 用于 Bus.publish 广播 */
    public static final BusEvent.Definition<CmdExePayload> CommandExecuted =
            BusEvent.define("command.executed", CmdExePayload.class);

    /** 命令执行事件载荷 */

    /** 命令输入类型 */
    /**
        * 执行斜杠命令 — 核心方法
        * 流程步骤：
        * 1. 查找命令定义
        * 2-3. 解析并清理参数
        * 4. 查找占位符位置
        * 5. 替换 $N 占位符
        * 6. 替换 $ARGUMENTS
        * 7. 追加原始参数（如无占位符）
        * 8. 执行 !`shell` 段
        * 9. 解析模型
        * 10. 解析 agent
        * 11-12. 解析模板 parts 和判断是否为 subtask
        * 13. 委托给 PromptEntry
        * 14. 发布命令执行事件
     */
    public static CommandResult promptCommand(CommandInput input, List<ChatMessage> messages) {
        String commandName = input.command; // 命令名称
        String sessionID = input.sessionID; // 会话 ID
        log.info("command", Map.of("sessionID", sessionID, "command", commandName));
        // Step 1: 查找命令定义
        CmdDefintion commandDef = CommandRegistry.getCommand(commandName);
        if (commandDef == null) {
            throw new IllegalArgumentException("Command not found: " + commandName);
        }
        // Step 2-3: 解析并清理参数
        String[] args = TemplateProcessor.parseArguments(input.arguments);
        // Step 4: 查找占位符位置
        String template = commandDef.getTemplate() != null ? commandDef.getTemplate() : "";
        int lastPlaceholderPosition = TemplateProcessor.computeLastPlaceholderPosition(template);
        // Step 5: 替换 $N 占位符
        String withArgs = TemplateProcessor.replacePlaceholders(template, args, lastPlaceholderPosition);
        // Step 6: 替换 $ARGUMENTS
        boolean usesArgumentsPlaceholder = template.contains("$ARGUMENTS");
        String processedTemplate = withArgs.replace("$ARGUMENTS",
                input.arguments != null ? input.arguments : "");
        // Step 7: 如果没有占位符，追加原始参数
        if (lastPlaceholderPosition == 0 && !usesArgumentsPlaceholder
                && input.arguments != null && !input.arguments.trim().isEmpty()) {
            processedTemplate = processedTemplate + "\n\n" + input.arguments;
        }
        // Step 8: 执行 !`shell` 段
        List<String> shellSegments = TemplateProcessor.extractShellSegments(processedTemplate);
        if (!shellSegments.isEmpty()) {
            List<String> results = new ArrayList<>();
            for (String segment : shellSegments) {
                results.add(TemplateProcessor.runShellSegment(segment));
            }
            processedTemplate = TemplateProcessor.replaceShellResults(processedTemplate, results);
        }
        processedTemplate = processedTemplate.trim();
        // Step 9: 解析模型 — commandDef.model → commandDef.agent's model → input.model → LastModel
        ModelInfo taskModel;
        if (commandDef.getModel() != null) {
            taskModel = ModelResolver.parseModel(commandDef.getModel());
        } else if (commandDef.getAgent() != null) {
            AgentInfo cmdAgent = Agent.get(commandDef.getAgent());
            if (cmdAgent != null && cmdAgent.getModel() != null) {
                taskModel = new ModelInfo(
                        cmdAgent.getModel().getProviderID(),
                        cmdAgent.getModel().getModelID());
            } else if (input.providerID != null && input.modelID != null) {
                taskModel = new ModelInfo(input.providerID, input.modelID);
            } else {
                taskModel = LastModel.lastModel(messages);
            }
        } else if (input.providerID != null && input.modelID != null) {
            taskModel = new ModelInfo(input.providerID, input.modelID);
        } else {
            taskModel = LastModel.lastModel(messages);
        }
        // Step 10: 解析 agent
        String defaultAgentName = Agent.defaultAgent() != null ? Agent.defaultAgent().getName() : "build";
        String agentName = commandDef.getAgent() != null ? commandDef.getAgent()
                : (input.agent != null ? input.agent : defaultAgentName);
        AgentInfo agent = Agent.get(agentName);
        if (agent == null) {
            Map<String, AgentInfo> allAgents = Agent.list();
            List<String> available = new ArrayList<>();
            for (Map.Entry<String, AgentInfo> entry : allAgents.entrySet()) {
                if (entry.getValue().getHidden() == null || !entry.getValue().getHidden()) {
                    available.add(entry.getKey());
                }
            }
            String hint = available.isEmpty() ? ""
                    : " Available agents: " + String.join(", ", available);
            throw new IllegalArgumentException("Agent not found: \"" + agentName + "\"." + hint);
        }
        // Step 11: 解析模板 parts
        List<MessagePart> templateParts = ResolvePromptParts.resolvePromptParts(processedTemplate);
        // Step 12: 判断是否为 subtask
        boolean isSubtask = ("subagent".equals(agent.getMode())
                && (commandDef.getSubtask() == null || commandDef.getSubtask()))
                || (commandDef.getSubtask() != null && commandDef.getSubtask());
        List<MessagePart> parts;
        if (isSubtask) {
            MessagePart subtaskPart = MessagePart.builder()
                    .type(MsgPartType.SUBTASK)
                    .id(Identifier.ascending("part"))
                    .sessionID(sessionID)
                    .agentName(agent.getName())
                    .build();
            parts = List.of(subtaskPart);
        } else {
            parts = new ArrayList<>(templateParts);
        }
        // Step 13: 委托给 PromptEntry
        PromptEntryInput promptInput = new PromptEntryInput(sessionID);
        promptInput.userContent = processedTemplate;
        promptInput.agentName = isSubtask ? (input.agent != null ? input.agent : defaultAgentName) : agentName;
        promptInput.modelID = taskModel.getModelID();
        promptInput.providerID = taskModel.getProviderID();
        ChatMessage result = PromptEntry.prompt(promptInput);
        // Step 14: 发布命令执行事件
        CmdExePayload executedPayload = new CmdExePayload();
        executedPayload.name = commandName;
        executedPayload.sessionID = sessionID;
        executedPayload.arguments = input.arguments != null ? input.arguments : "";
        executedPayload.messageID = result != null && result.getInfo() != null
                ? result.getInfo().getId() : "";
        Bus.publish(CommandExecuted, executedPayload);
        log.info("command completed", Map.of("sessionID", sessionID, "command", commandName));
        if (result != null) {
            return new CommandResult(result.getInfo(), result.getParts());
        }
        MessageInfo info = MessageInfo.infoBuilder()
                .type(ChatMsgType.ASSISTANT)
                .id(Identifier.ascending("message"))
                .sessionId(sessionID)
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis())
                .agent(agentName)
                .providerID(taskModel.getProviderID())
                .modelID(taskModel.getModelID())
                .build();
        return new CommandResult(info, parts);
    }
}
