package com.winning.ihs.agentrt.core.project;

import java.util.Map;

/**
 * 项目状态管理 — 对应 TS 端 project/State.ts。
 *
 * TS State 管理项目的运行时状态：
 * - Session 状态、Model 状态、配置覆盖
 *
 * Java 适配：结构化一对一对齐。
 */
public class State {

    private String projectID;                       // 项目唯一标识
    private Map<String, Object> sessionState = Map.of();    // Session 状态
    private Map<String, Object> modelState = Map.of();      // Model 状态
    private Map<String, Object> configOverrides = Map.of(); // 配置覆盖

    /**
     * 合并状态与覆盖 — 对应 TS 端 State.merge()。
     * 使用另一个状态的 session/model 值，保留 configOverrides。
     */
    public State merge(State other) {
        State merged = new State();
        merged.setProjectID(this.projectID);            // 保留原项目 ID
        merged.setSessionState(other.sessionState);     // 使用另一个的 Session 状态
        merged.setModelState(other.modelState);         // 使用另一个的 Model 状态
        merged.setConfigOverrides(other.configOverrides); // 使用另一个的配置覆盖
        return merged;
    }

    public State() { }

    public String getProjectID() { return this.projectID; }
    public void setProjectID(String projectID) { this.projectID = projectID; }
    public Map<String, Object> getSessionState() { return this.sessionState; }
    public void setSessionState(Map<String, Object> sessionState) { this.sessionState = sessionState; }
    public Map<String, Object> getModelState() { return this.modelState; }
    public void setModelState(Map<String, Object> modelState) { this.modelState = modelState; }
    public Map<String, Object> getConfigOverrides() { return this.configOverrides; }
    public void setConfigOverrides(Map<String, Object> configOverrides) { this.configOverrides = configOverrides; }
}