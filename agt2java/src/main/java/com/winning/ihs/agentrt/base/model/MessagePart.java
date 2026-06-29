package com.winning.ihs.agentrt.base.model;

import com.winning.ihs.agentrt.msg.core.MsgPartBuilder;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import com.winning.ihs.agentrt.msg.token.TokenUsage;
import com.winning.ihs.agentrt.base.convert.Char19TimestampConverter;
import com.winning.ihs.agentrt.msg.part.ToolState;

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
import java.util.List;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
/**
 * 消息分片 — JPA 表 agentrt_part（对齐 TS）+ 协议字段（存 data JSON）。
 */
@Entity
@Table(name = "agentrt_part", indexes = {
        @Index(name = "idx_agentrt_part_message_id", columnList = "message_id, id"),
        @Index(name = "idx_agentrt_part_session", columnList = "session_id")
})
public class MessagePart {

    @Id
    @Column(columnDefinition = "TEXT")
    private String id;

    @Column(name = "message_id", nullable = false, columnDefinition = "TEXT")
    private String messageID;

    @Column(name = "session_id", nullable = false, columnDefinition = "TEXT")
    private String sessionID;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "created_at", nullable = false, columnDefinition = "CHAR(19)")
    @JsonIgnore
    private Long rowCreatedAt;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "updated_at", nullable = false, columnDefinition = "CHAR(19)")
    @JsonIgnore
    private Long rowUpdatedAt;

    @Column(nullable = false, columnDefinition = "TEXT")
    @JsonIgnore
    private String data;

    @Transient
    private MsgPartType type;
    @Transient
    private String text;
    @Transient
    private Boolean synthetic;
    @Transient
    private Boolean ignored;
    @Transient
    private String callID;
    @Transient
    private String tool;
    @Transient
    private ToolState state;
    @Transient
    private Map<String, Object> metadata;
    @Transient
    private String reasoning;
    @Transient
    private String reasoningId;
    @Transient
    private String reason;
    @Transient
    private String snapshot;
    @Transient
    private Double cost;
    @Transient
    private TokenUsage tokens;
    @Transient
    private String hash;
    @Transient
    private List<String> files;
    @Transient
    private Integer attempt;
    @Transient
    private String agentName;
    @Transient
    private Long startTime;
    @Transient
    private Long endTime;
    @Transient
    private String mime;
    @Transient
    private String filename;
    @Transient
    private String url;
    @Transient
    private Map<String, Object> source;

    public MessagePart() {
    }

    public MessagePart(MsgPartType type, String id, String messageID, String sessionID, String text,
                       Boolean synthetic, Boolean ignored, String callID, String tool, ToolState state,
                       Map<String, Object> metadata, String reasoning, String reasoningId, String reason,
                       String snapshot, Double cost, TokenUsage tokens, String hash, List<String> files,
                       Integer attempt, String agentName, Long startTime, Long endTime) {
        this(type, id, messageID, sessionID, text, synthetic, ignored, callID, tool, state,
                metadata, reasoning, reasoningId, reason, snapshot, cost, tokens, hash, files,
                attempt, agentName, startTime, endTime, null, null, null, null);
    }

    public MessagePart(MsgPartType type, String id, String messageID, String sessionID, String text,
                       Boolean synthetic, Boolean ignored, String callID, String tool, ToolState state,
                       Map<String, Object> metadata, String reasoning, String reasoningId, String reason,
                       String snapshot, Double cost, TokenUsage tokens, String hash, List<String> files,
                       Integer attempt, String agentName, Long startTime, Long endTime,
                       String mime, String filename, String url, Map<String, Object> source) {
        this.type = type;
        this.id = id;
        this.messageID = messageID;
        this.sessionID = sessionID;
        this.text = text;
        this.synthetic = synthetic;
        this.ignored = ignored;
        this.callID = callID;
        this.tool = tool;
        this.state = state;
        this.metadata = metadata;
        this.reasoning = reasoning;
        this.reasoningId = reasoningId;
        this.reason = reason;
        this.snapshot = snapshot;
        this.cost = cost;
        this.tokens = tokens;
        this.hash = hash;
        this.files = files;
        this.attempt = attempt;
        this.agentName = agentName;
        this.startTime = startTime;
        this.endTime = endTime;
        this.mime = mime;
        this.filename = filename;
        this.url = url;
        this.source = source;
    }

    public MsgPartType getType() {
        return type;
    }

    public void setType(MsgPartType type) {
        this.type = type;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getMessageID() {
        return messageID;
    }

    public void setMessageID(String messageID) {
        this.messageID = messageID;
    }

    public String getSessionID() {
        return sessionID;
    }

    public void setSessionID(String sessionID) {
        this.sessionID = sessionID;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public Boolean getSynthetic() {
        return synthetic;
    }

    public void setSynthetic(Boolean synthetic) {
        this.synthetic = synthetic;
    }

    public Boolean getIgnored() {
        return ignored;
    }

    public void setIgnored(Boolean ignored) {
        this.ignored = ignored;
    }

    public String getCallID() {
        return callID;
    }

    public void setCallID(String callID) {
        this.callID = callID;
    }

    public String getTool() {
        return tool;
    }

    public void setTool(String tool) {
        this.tool = tool;
    }

    public ToolState getState() {
        return state;
    }

    public void setState(ToolState state) {
        this.state = state;
    }

    public Map<String, Object> getMetadata() {
        return metadata;
    }

    public void setMetadata(Map<String, Object> metadata) {
        this.metadata = metadata;
    }

    public String getReasoning() {
        return reasoning;
    }

    public void setReasoning(String reasoning) {
        this.reasoning = reasoning;
    }

    public String getReasoningId() {
        return reasoningId;
    }

    public void setReasoningId(String reasoningId) {
        this.reasoningId = reasoningId;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getSnapshot() {
        return snapshot;
    }

    public void setSnapshot(String snapshot) {
        this.snapshot = snapshot;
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

    public String getHash() {
        return hash;
    }

    public void setHash(String hash) {
        this.hash = hash;
    }

    public List<String> getFiles() {
        return files;
    }

    public void setFiles(List<String> files) {
        this.files = files;
    }

    public Integer getAttempt() {
        return attempt;
    }

    public void setAttempt(Integer attempt) {
        this.attempt = attempt;
    }

    public String getAgentName() {
        return agentName;
    }

    public void setAgentName(String agentName) {
        this.agentName = agentName;
    }

    @JsonIgnore
    public Long getRowCreatedAt() {
        return rowCreatedAt;
    }

    public void setRowCreatedAt(Long rowCreatedAt) {
        this.rowCreatedAt = rowCreatedAt;
    }

    @JsonIgnore
    public Long getRowUpdatedAt() {
        return rowUpdatedAt;
    }

    public void setRowUpdatedAt(Long rowUpdatedAt) {
        this.rowUpdatedAt = rowUpdatedAt;
    }

    @JsonIgnore
    public String getData() {
        return data;
    }

    public void setData(String data) {
        this.data = data;
    }

    @JsonIgnore
    public Long getStartTime() {
        return startTime;
    }

    public void setStartTime(Long startTime) {
        this.startTime = startTime;
    }

    @JsonIgnore
    public Long getEndTime() {
        return endTime;
    }

    public void setEndTime(Long endTime) {
        this.endTime = endTime;
    }

    public String getMime() {
        return mime;
    }

    public void setMime(String mime) {
        this.mime = mime;
    }

    public String getFilename() {
        return filename;
    }

    public void setFilename(String filename) {
        this.filename = filename;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public Map<String, Object> getSource() {
        return source;
    }

    public void setSource(Map<String, Object> source) {
        this.source = source;
    }

    @JsonProperty("time")
    public Map<String, Long> getTime() {
        Map<String, Long> time = new LinkedHashMap<>();
        if (startTime != null) time.put("start", startTime);
        if (endTime != null) time.put("end", endTime);
        return time;
    }

    @JsonProperty("time")
    public void setTime(Map<String, Long> time) {
        if (time != null) {
            this.startTime = time.get("start");
            this.endTime = time.get("end");
        }
    }

    public static MessagePart textPart(String id, String sessionID, String messageID, String text) {
        return MessagePart.builder().type(MsgPartType.TEXT).id(id).sessionID(sessionID)
                .messageID(messageID).text(text).build();
    }

    public static MessagePart toolPartPending(String id, String sessionID, String messageID,
                                              String callID, String toolName) {
        return MessagePart.builder().type(MsgPartType.TOOL).id(id).sessionID(sessionID)
                .messageID(messageID).callID(callID).tool(toolName)
                .state(ToolState.pending(Map.of(), "")).build();
    }

    public static MessagePart stepStartPart(String id, String sessionID, String messageID, String snapshotId) {
        return MessagePart.builder().type(MsgPartType.STEP_START).id(id).sessionID(sessionID)
                .messageID(messageID).snapshot(snapshotId).build();
    }

    public static MessagePart stepFinishPart(String id, String sessionID, String messageID, String reason,
                                             Double cost, TokenUsage tokens) {
        return MessagePart.builder().type(MsgPartType.STEP_FINISH).id(id).sessionID(sessionID)
                .messageID(messageID).reason(reason).cost(cost).tokens(tokens).build();
    }

    public static MsgPartBuilder builder() {
        return new MsgPartBuilder();
    }
}
