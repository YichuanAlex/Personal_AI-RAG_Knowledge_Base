package com.winning.ihs.agentrt.msg.core;

import com.fasterxml.jackson.annotation.JsonValue;

// 消息 V2 分片类型，序列化时转为小写并以连字符连接
public enum MsgPartType {
    TEXT, TOOL, REASONING, STEP_START, STEP_FINISH, PATCH, COMPACT, SUBTASK, AGENT, RETRY, FILE;

    @JsonValue
    public String getValue() {
        return name().toLowerCase().replace('_', '-');
    }
}
