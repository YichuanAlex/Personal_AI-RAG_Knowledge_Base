package com.winning.ihs.agentrt.base.agtdto;

import java.util.List;
import java.util.Map;

/**
 * 与 TS 版前端 SessionApi.ts 的 prompt_async 请求体格式一致：
 * { parts: [{type:"text",text:"..."}], agent:"coordinator", model:{providerID:"...",modelID:"..."} }
 */
public class PromptRequest {
    private List<Map<String, String>> parts; // 用户输入的多段文本（如 [{type:"text",text:"..."}]）
    private String agent; // 指定的 agent 名称
    private ModelRef model; // 模型引用（providerID/modelID 组合）
    private String command; // 指定的 slash 命令

    // 兼容旧格式：content 字段直接作为文本
    private String content;

    /** 前端传入的追加系统提示（如患者上下文），注入到系统提示尾部 */
    private String system;

    /** 群组 v0.6 用户路由（slash / chip / @） */
    private Map<String, Object> groupRouting;

    public PromptRequest() { }

    /** 获取用户输入文本：优先从 parts 提取，兼容 content 字段 */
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

    /** 获取模型标识：从嵌套对象中提取 providerID/modelID 组合 */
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
    public Map<String, Object> getGroupRouting() { return groupRouting; }
    public void setGroupRouting(Map<String, Object> groupRouting) { this.groupRouting = groupRouting; }

    /**
     * 前端 model 字段格式：{providerID: "wxp-dashscope", modelID: "glm-5"}
     */
    public static class ModelRef {
        private String providerID; // 供应商 ID（如 "wxp-dashscope"）
        private String modelID; // 模型 ID（如 "glm-5"）

        public ModelRef() { }

        public String getProviderID() { return providerID; }
        public void setProviderID(String providerID) { this.providerID = providerID; }
        public String getModelID() { return modelID; }
        public void setModelID(String modelID) { this.modelID = modelID; }

        /** 返回 "providerID/modelID" 格式，与 TS 版一致 */
        @Override
        public String toString() {
            if (providerID != null && modelID != null) {
                return providerID + "/" + modelID;
            }
            return modelID != null ? modelID : providerID;
        }
    }
}