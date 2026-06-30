package com.winning.ihs.agentrt.base.agtdto;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 与 TS 版前端 {@code SessionApi.postPromptAsync} 请求体一致。
 *
 * <pre>{@code
 * {
 *   "parts": [{ "type": "text", "text": "..." }, { "type": "file", "mime": "...", "filename": "...", "source": {...} }],
 *   "agent": "stkhds",
 *   "model": { "providerID": "...", "modelID": "..." },
 *   "group": { "id": "stock-team", "active": true, "routing": { ... } }
 * }
 * }</pre>
 *
 * @see PromptGroup
 */
public class PromptRequest {
    /** 用 Object 承载：file part 的 source 是嵌套对象，String 无法表达 */
    private List<Map<String, Object>> parts;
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
            for (Map<String, Object> part : parts) {
                if ("text".equals(part.get("type")) && part.get("text") != null) {
                    sb.append(part.get("text"));
                }
            }
            return sb.toString();
        }
        return content;
    }

    public void setContent(String content) { this.content = content; }
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> getParts() { return parts; }
    public void setParts(List<Map<String, Object>> parts) { this.parts = parts; }
    public String getAgent() { return agent; }
    public void setAgent(String agent) { this.agent = agent; }

    /**
     * 提取 parts 中的工作区行内文件引用 file part（带 source.text 区间），
     * 用于持久化到用户消息，使渲染端能整体高亮 {@code @绝对路径}（含空格）。
     */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> getInlineFileParts() {
        if (parts == null || parts.isEmpty()) return List.of();
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> part : parts) {
            if (!"file".equals(part.get("type"))) continue;
            Object source = part.get("source");
            if (!(source instanceof Map)) continue;
            Map<String, Object> src = (Map<String, Object>) source;
            Object text = src.get("text");
            if (!(text instanceof Map)) continue;
            Map<String, Object> textRange = (Map<String, Object>) text;
            if (textRange.get("start") != null && textRange.get("end") != null) {
                result.add(part);
            }
        }
        return result;
    }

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
