package com.winning.ihs.agentrt.msg.core;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.token.TokenUsage;

import com.winning.ihs.agentrt.msg.part.ToolState;

import java.util.List;
import java.util.Map;

public class MsgPartBuilder {

    private MsgPartType type;
    private String id;
    private String messageID;
    private String sessionID;
    private String text;
    private Boolean synthetic;
    private Boolean ignored;
    private String callID;
    private String tool;
    private ToolState state;
    private Map<String, Object> metadata;
    private String reasoning;
    private String reasoningId;
    private String reason;
    private String snapshot;
    private Double cost;
    private TokenUsage tokens;
    private String hash;
    private List<String> files;
    private Integer attempt;
    private String agentName;
    private Long startTime;
    private Long endTime;
    private String mime;
    private String filename;
    private String url;
    private Map<String, Object> source;

    public MsgPartBuilder type(MsgPartType type) {
        this.type = type;
        return this;
    }

    public MsgPartBuilder id(String id) {
        this.id = id;
        return this;
    }

    public MsgPartBuilder messageID(String messageID) {
        this.messageID = messageID;
        return this;
    }

    public MsgPartBuilder sessionID(String sessionID) {
        this.sessionID = sessionID;
        return this;
    }

    public MsgPartBuilder text(String text) {
        this.text = text;
        return this;
    }

    public MsgPartBuilder synthetic(Boolean synthetic) {
        this.synthetic = synthetic;
        return this;
    }

    public MsgPartBuilder ignored(Boolean ignored) {
        this.ignored = ignored;
        return this;
    }

    public MsgPartBuilder callID(String callID) {
        this.callID = callID;
        return this;
    }

    public MsgPartBuilder tool(String tool) {
        this.tool = tool;
        return this;
    }

    public MsgPartBuilder state(ToolState state) {
        this.state = state;
        return this;
    }

    public MsgPartBuilder metadata(Map<String, Object> metadata) {
        this.metadata = metadata;
        return this;
    }

    public MsgPartBuilder reasoning(String reasoning) {
        this.reasoning = reasoning;
        return this;
    }

    public MsgPartBuilder reasoningId(String reasoningId) {
        this.reasoningId = reasoningId;
        return this;
    }

    public MsgPartBuilder reason(String reason) {
        this.reason = reason;
        return this;
    }

    public MsgPartBuilder snapshot(String snapshot) {
        this.snapshot = snapshot;
        return this;
    }

    public MsgPartBuilder cost(Double cost) {
        this.cost = cost;
        return this;
    }

    public MsgPartBuilder tokens(TokenUsage tokens) {
        this.tokens = tokens;
        return this;
    }

    public MsgPartBuilder hash(String hash) {
        this.hash = hash;
        return this;
    }

    public MsgPartBuilder files(List<String> files) {
        this.files = files;
        return this;
    }

    public MsgPartBuilder attempt(Integer attempt) {
        this.attempt = attempt;
        return this;
    }

    public MsgPartBuilder agentName(String agentName) {
        this.agentName = agentName;
        return this;
    }

    public MsgPartBuilder startTime(Long startTime) {
        this.startTime = startTime;
        return this;
    }

    public MsgPartBuilder endTime(Long endTime) {
        this.endTime = endTime;
        return this;
    }

    public MsgPartBuilder mime(String mime) {
        this.mime = mime;
        return this;
    }

    public MsgPartBuilder filename(String filename) {
        this.filename = filename;
        return this;
    }

    public MsgPartBuilder url(String url) {
        this.url = url;
        return this;
    }

    public MsgPartBuilder source(Map<String, Object> source) {
        this.source = source;
        return this;
    }

    public MessagePart build() {
        return new MessagePart(type, id, messageID, sessionID, text, synthetic, ignored, callID, tool,
                state, metadata, reasoning, reasoningId, reason, snapshot, cost, tokens, hash,
                files, attempt, agentName, startTime, endTime, mime, filename, url, source);
    }
}
