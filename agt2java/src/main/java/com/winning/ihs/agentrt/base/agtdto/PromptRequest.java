package com.winning.ihs.agentrt.base.agtdto;

import java.util.List;
import java.util.Map;

/**
 * 与 TS 版前端 {@code SessionApi.postPromptAsync} 请求体一致。
 *
 * <pre>{@code
 * {
 *   "parts": [{ "type": "text", "text": "..." }],
 *   "agent": "stkhds",
 *   "model": { "providerID": "...", "modelID": "..." },
 *   "group": { "id": "stock-team", "active": true, "routing": { ... } }
 * }
 * }</pre>
 *
 * @see PromptGroup
 */
public class PromptRequest {
    private List<Map<String, String>> parts;
    private String agent;
    private ModelRef model;
    private String command;

    /** 兼容旧格式：content 字段直接作为文本 */
    private String content;

    /** 前端传入的追加系统提示（如患者上下文），注入到系统提示尾部 */
    private String system;

    /**
     * 群会商上下文。单 agent 会话省略。
     * 进入 prompt 管线前由 {@link com.winning.ihs.agentrt.chat.service.PromptInternalExecutor#applyGroupContext}
     * 写入 session 并必要时启动 {@link com.winning.ihs.agentrt.chat.group.GroupSessionState}。
     */
    private PromptGroup group;

    public PromptRequest() { }

    public String getContent() {
        if (parts != null && !parts.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (Map<String, String> part : parts) {
                if ("text".equals(part.get("type")) && part.get("text") != null) {
                    sb.append(part.get("text"));
                }
            }
            return sb.toString();
        }
        return content;
    }

    public void setContent(String content) { this.content = content; }
    public List<Map<String, String>> getParts() { return parts; }
    public void setParts(List<Map<String, String>> parts) { this.parts = parts; }
    public String getAgent() { return agent; }
    public void setAgent(String agent) { this.agent = agent; }

    public String getModel() {
        if (model != null) {
            return model.toString();
        }
        return null;
    }

    public void setModel(ModelRef model) { this.model = model; }
    public String getCommand() { return command; }
    public void setCommand(String command) { this.command = command; }
    public String getSystem() { return system; }
    public void setSystem(String system) { this.system = system; }
    public PromptGroup getGroup() { return group; }
    public void setGroup(PromptGroup group) { this.group = group; }

    public static class ModelRef {
        private String providerID;
        private String modelID;

        public ModelRef() { }

        public String getProviderID() { return providerID; }
        public void setProviderID(String providerID) { this.providerID = providerID; }
        public String getModelID() { return modelID; }
        public void setModelID(String modelID) { this.modelID = modelID; }

        @Override
        public String toString() {
            if (providerID != null && modelID != null) {
                return providerID + "/" + modelID;
            }
            return modelID != null ? modelID : providerID;
        }
    }
}
