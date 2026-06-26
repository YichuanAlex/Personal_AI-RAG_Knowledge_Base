package com.winning.ihs.agentrt.msg.part;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Tool state lifecycle — mirrors TS ToolState discriminated union.
 * Canonical definition merged from MessageV2 and MessagePart.
 * Includes ToolStatus enum and all convenience factory methods.
 */
// 工具状态生命周期，对应 TS 侧的 ToolState 区分联合，合并了 MessageV2 和 MessagePart 的定义，包含状态枚举和便捷工厂方法
public class ToolState {

    // 工具状态枚举：待执行(PENDING)、运行中(RUNNING)、已完成(COMPLETED)、出错(ERROR)
    public enum ToolStatus {
        PENDING, RUNNING, COMPLETED, ERROR;

        @com.fasterxml.jackson.annotation.JsonValue
        public String getValue() {
            return name().toLowerCase();
        }
    }

    private ToolStatus status; // 当前状态
    private Map<String, Object> input; // 工具调用输入参数
    private String raw; // 原始输入字符串（JSON）
    private String output; // 工具调用输出结果
    private String title; // 工具调用标题
    private Map<String, Object> metadata; // 工具调用元数据
    private String error; // 错误信息
    private Long startTime; // 开始时间戳
    private Long endTime; // 结束时间戳

    public ToolState() { }

    public ToolState(ToolStatus status, Map<String, Object> input, String raw, String output, String title, Map<String, Object> metadata, String error, Long startTime, Long endTime) {
        this.status = status;
        this.input = input;
        this.raw = raw;
        this.output = output;
        this.title = title;
        this.metadata = metadata;
        this.error = error;
        this.startTime = startTime;
        this.endTime = endTime;
    }

    public ToolStatus getStatus() { return status; }
    public void setStatus(ToolStatus status) { this.status = status; }
    public Map<String, Object> getInput() { return input; }
    public void setInput(Map<String, Object> input) { this.input = input; }
    public String getRaw() { return raw; }
    public void setRaw(String raw) { this.raw = raw; }
    public String getOutput() { return output; }
    public void setOutput(String output) { this.output = output; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public Map<String, Object> getMetadata() { return metadata; }
    public void setMetadata(Map<String, Object> metadata) { this.metadata = metadata; }
    public String getError() { return error; }
    public void setError(String error) { this.error = error; }

    @JsonIgnore
    public Long getStartTime() { return startTime; }
    public void setStartTime(Long startTime) { this.startTime = startTime; }

    @JsonIgnore
    public Long getEndTime() { return endTime; }
    public void setEndTime(Long endTime) { this.endTime = endTime; }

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

    // ==== 便捷工厂方法 ====

    // 创建"待执行"状态的工厂方法
    public static ToolState pending(Map<String, Object> input, String raw) {
        return ToolState.builder()
                .status(ToolStatus.PENDING)
                .input(input != null ? input : Map.of())
                .raw(raw != null ? raw : "")
                .startTime(System.currentTimeMillis())
                .build();
    }

    // 创建"运行中"状态的工厂方法
    public static ToolState running(Map<String, Object> input) {
        return ToolState.builder()
                .status(ToolStatus.RUNNING)
                .input(input != null ? input : Map.of())
                .startTime(System.currentTimeMillis())
                .build();
    }

    // 创建"已完成"状态的工厂方法
    public static ToolState completed(Map<String, Object> input, String output, String title,
                                      Map<String, Object> metadata, Long startTime) {
        return ToolState.builder()
                .status(ToolStatus.COMPLETED)
                .input(input)
                .output(output)
                .title(title != null ? title : "")
                .metadata(metadata)
                .startTime(startTime)
                .endTime(System.currentTimeMillis())
                .build();
    }

    // 创建"出错"状态的工厂方法
    public static ToolState error(Map<String, Object> input, String errorMsg, Long startTime) {
        return ToolState.builder()
                .status(ToolStatus.ERROR)
                .input(input)
                .error(errorMsg)
                .startTime(startTime != null ? startTime : System.currentTimeMillis())
                .endTime(System.currentTimeMillis())
                .build();
    }

    // 构建器模式入口
    public static ToolStateBuilder builder() { return new ToolStateBuilder(); }

    // 工具状态的构建器类
    public static class ToolStateBuilder {
        private ToolStatus status; // 待构建的状态
        private Map<String, Object> input; // 待构建的输入参数
        private String raw; // 待构建的原始输入
        private String output; // 待构建的输出结果
        private String title; // 待构建的标题
        private Map<String, Object> metadata; // 待构建的元数据
        private String error; // 待构建的错误信息
        private Long startTime; // 待构建的开始时间
        private Long endTime; // 待构建的结束时间

        public ToolStateBuilder status(ToolStatus status) { this.status = status; return this; }
        public ToolStateBuilder input(Map<String, Object> input) { this.input = input; return this; }
        public ToolStateBuilder raw(String raw) { this.raw = raw; return this; }
        public ToolStateBuilder output(String output) { this.output = output; return this; }
        public ToolStateBuilder title(String title) { this.title = title; return this; }
        public ToolStateBuilder metadata(Map<String, Object> metadata) { this.metadata = metadata; return this; }
        public ToolStateBuilder error(String error) { this.error = error; return this; }
        public ToolStateBuilder startTime(Long startTime) { this.startTime = startTime; return this; }
        public ToolStateBuilder endTime(Long endTime) { this.endTime = endTime; return this; }
        public ToolState build() { return new ToolState(status, input, raw, output, title, metadata, error, startTime, endTime); }
    }
}