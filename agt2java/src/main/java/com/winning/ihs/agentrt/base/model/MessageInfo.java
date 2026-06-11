package com.winning.ihs.agentrt.base.model;

import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.msg.token.TokenUsage;
import com.winning.ihs.agentrt.base.convert.Char19TimestampConverter;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import java.util.LinkedHashMap;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
/**
 * 消息元信息 — JPA 表 agentrt_message（对齐 TS）+ 协议/SSE 字段（存 data JSON）。
 * <p>表列：id、session_id、created_at、updated_at、data；其余字段 {@link Transient}，经 SessionRowMapper 读写 data。
 */
@Entity
@Table(name = "agentrt_message", indexes = {
        @Index(name = "idx_agentrt_message_session_time_id", columnList = "session_id, created_at, id")
})
public class MessageInfo {
    public enum MessageType {
        USER, ASSISTANT, SYSTEM
    }

    @Id
    @Column(columnDefinition = "TEXT")
    private String id;

    @Column(name = "session_id", nullable = false, columnDefinition = "TEXT")
    private String sessionId;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "created_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long createdAt;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "updated_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long updatedAt;

    /** MessageV2.Info JSON（不含 id、sessionID）；MyBatis 落库前由 SessionRowMapper 填充。 */
    @Column(nullable = false, columnDefinition = "TEXT")
    @JsonIgnore
    private String data;

    @Transient
    private MessageType type;
    @Transient
    private String parentId;
    @Transient
    private Long completedAt;
    @Transient
    private String finish;
    @Transient
    private String model;
    @Transient
    private String agent;
    @Transient
    private Boolean summary;
    @Transient
    private String error;
    @Transient
    private TokenUsage tokens;
    @Transient
    private Double cost;
    @Transient
    private String providerID;
    @Transient
    private String modelID;
    @Transient
    private String directory;

    public MessageInfo() {
    }

    public MessageInfo(MessageType type, String id, String sessionId, String parentId,
                       Long createdAt, Long updatedAt, Long completedAt, String finish,
                       String model, String agent, Boolean summary, String error,
                       TokenUsage tokens, Double cost, String providerID, String modelID) {
        this.type = type;
        this.id = id;
        this.sessionId = sessionId;
        this.parentId = parentId;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.completedAt = completedAt;
        this.finish = finish;
        this.model = model;
        this.agent = agent;
        this.summary = summary;
        this.error = error;
        this.tokens = tokens;
        this.cost = cost;
        this.providerID = providerID;
        this.modelID = modelID;
    }

    // 获取消息类型（不序列化到 JSON）
    @JsonIgnore
    public MessageType getType() {
        return type;
    }

    public void setType(MessageType type) {
        this.type = type;
    }

    @JsonIgnore
    public ChatMsgType getMessageType() {
        return type != null ? ChatMsgType.valueOf(type.name()) : null;
    }

    public void setMessageType(ChatMsgType type) {
        this.type = type != null ? MessageInfo.MessageType.valueOf(type.name()) : null;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    // 序列化时将 sessionId 映射为 sessionID
    @JsonProperty("sessionID")
    public String getSessionId() {
        return sessionId;
    }

    // 序列化时将 sessionId 映射为 sessionID
    @JsonProperty("sessionID")
    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    // 序列化时将 parentId 映射为 parentID
    @JsonProperty("parentID")
    public String getParentId() {
        return parentId;
    }

    // 序列化时将 parentId 映射为 parentID
    @JsonProperty("parentID")
    public void setParentId(String parentId) {
        this.parentId = parentId;
    }

    @JsonIgnore
    public Long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Long createdAt) {
        this.createdAt = createdAt;
    }

    @JsonIgnore
    public Long getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Long updatedAt) {
        this.updatedAt = updatedAt;
    }

    @JsonIgnore
    public String getData() {
        return data;
    }

    public void setData(String data) {
        this.data = data;
    }

    @JsonIgnore
    public Long getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Long completedAt) {
        this.completedAt = completedAt;
    }

    public String getFinish() {
        return finish;
    }

    public void setFinish(String finish) {
        this.finish = finish;
    }

    @JsonIgnore
    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public String getAgent() {
        return agent;
    }

    public void setAgent(String agent) {
        this.agent = agent;
    }

    @JsonIgnore
    public Boolean getSummary() {
        return summary;
    }

    public void setSummary(Boolean summary) {
        this.summary = summary;
    }

    public String getError() {
        return error;
    }

    public void setError(String error) {
        this.error = error;
    }

    public Double getCost() {
        return cost;
    }

    public void setCost(Double cost) {
        this.cost = cost;
    }

    public TokenUsage getTokens() {
        return tokens;
    }

    public void setTokens(TokenUsage tokens) {
        this.tokens = tokens;
    }

    /** 落库前规范化 model / modelID（写入 data JSON 前调用）。 */
    public void prepareForPersistence() {
        if ((model == null || model.isBlank()) && modelID != null && !modelID.isBlank()) {
            model = modelID;
        }
        if ((modelID == null || modelID.isBlank()) && model != null && !model.isBlank()) {
            modelID = model;
        }
    }

    public String getProviderID() {
        return providerID;
    }

    public void setProviderID(String providerID) {
        this.providerID = providerID;
    }

    public String getModelID() {
        return modelID;
    }

    public void setModelID(String modelID) {
        this.modelID = modelID;
    }

    @JsonIgnore
    public String getDirectory() {
        return directory;
    }

    public void setDirectory(String directory) {
        this.directory = directory;
    }

    // 序列化时将 type 映射为 role 字段（小写角色名）
    @JsonProperty("role")
    public String getRole() {
        if (type == null) return null;
        return type.name().toLowerCase();
    }

    // 序列化时将 type 映射为 role 字段（小写角色名）
    @JsonProperty("role")
    public void setRole(String role) {
        if (role != null && !role.isEmpty()) {
            this.type = MessageInfo.MessageType.valueOf(role.toUpperCase());
        }
    }

    // 序列化时间信息为 "time" 字段（包含 created 和 completed）
    @JsonProperty("time")
    public Map<String, Long> getTime() {
        Map<String, Long> time = new LinkedHashMap<>();
        if (createdAt != null) time.put("created", createdAt);
        if (completedAt != null) time.put("completed", completedAt);
        return time;
    }

    // 序列化时间信息为 "time" 字段（包含 created 和 completed）
    @JsonProperty("time")
    public void setTime(Map<String, Long> time) {
        if (time != null) {
            this.createdAt = time.get("created");
            this.completedAt = time.get("completed");
        }
    }

    // 模式字段，固定返回 "default"
    @JsonProperty("mode")
    public String getMode() {
        return "default";
    }

    // 模式字段，固定返回 "default"
    @JsonProperty("mode")
    public void setMode(String mode) {
        // always "default", ignore deserialized value
    }

    // 序列化路径信息为 "path" 字段（包含 cwd 和 root）
    @JsonProperty("path")
    public Map<String, String> getPath() {
        String dir = directory != null ? directory : "";
        Map<String, String> path = new LinkedHashMap<>();
        path.put("cwd", dir);
        path.put("root", dir);
        return path;
    }

    // 序列化路径信息为 "path" 字段（包含 cwd 和 root）
    @JsonProperty("path")
    public void setPath(Map<String, String> path) {
        if (path != null) {
            this.directory = path.get("cwd");
        }
    }

    // 构建器模式入口
    public static MessageInfoBuilder builder() {
        return new MessageInfoBuilder();
    }

    // 兼容 MessageInfo 的构建器入口
    public static MessageInfoBuilder infoBuilder() {
        return new MessageInfoBuilder();
    }

    // 消息元信息的构建器类
    public static class MessageInfoBuilder {
        private MessageType type;
        private String id;
        private String sessionId;
        private String parentId;
        private Long createdAt;
        private Long updatedAt;
        private Long completedAt;
        private String finish;
        private String model;
        private String agent;
        private Boolean summary;
        private String error;
        private TokenUsage tokens;
        private Double cost;
        private String providerID;
        private String modelID;
        private String directory;

        public MessageInfoBuilder type(MessageType type) {
            this.type = type;
            return this;
        }

        public MessageInfoBuilder type(ChatMsgType type) {
            this.type = type != null ? MessageInfo.MessageType.valueOf(type.name()) : null;
            return this;
        }

        public MessageInfoBuilder id(String id) {
            this.id = id;
            return this;
        }

        public MessageInfoBuilder sessionId(String sessionId) {
            this.sessionId = sessionId;
            return this;
        }

        public MessageInfoBuilder parentId(String parentId) {
            this.parentId = parentId;
            return this;
        }

        public MessageInfoBuilder createdAt(Long createdAt) {
            this.createdAt = createdAt;
            return this;
        }

        public MessageInfoBuilder updatedAt(Long updatedAt) {
            this.updatedAt = updatedAt;
            return this;
        }

        public MessageInfoBuilder completedAt(Long completedAt) {
            this.completedAt = completedAt;
            return this;
        }

        public MessageInfoBuilder finish(String finish) {
            this.finish = finish;
            return this;
        }

        public MessageInfoBuilder model(String model) {
            this.model = model;
            return this;
        }

        public MessageInfoBuilder agent(String agent) {
            this.agent = agent;
            return this;
        }

        public MessageInfoBuilder summary(Boolean summary) {
            this.summary = summary;
            return this;
        }

        public MessageInfoBuilder error(String error) {
            this.error = error;
            return this;
        }

        public MessageInfoBuilder tokens(TokenUsage tokens) {
            this.tokens = tokens;
            return this;
        }

        public MessageInfoBuilder cost(Double cost) {
            this.cost = cost;
            return this;
        }

        public MessageInfoBuilder providerID(String providerID) {
            this.providerID = providerID;
            return this;
        }

        public MessageInfoBuilder modelID(String modelID) {
            this.modelID = modelID;
            return this;
        }

        public MessageInfoBuilder directory(String directory) {
            this.directory = directory;
            return this;
        }

        // 构建并返回 MessageInfo 实例，额外设置 directory 字段
        public MessageInfo build() {
            MessageInfo info = new MessageInfo(type, id, sessionId, parentId, createdAt, updatedAt,
                    completedAt, finish, model, agent, summary, error, tokens, cost, providerID, modelID);
            info.setDirectory(directory);
            return info;
        }
    }
}
