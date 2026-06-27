package com.winning.ihs.agentrt.asset.agent;

import com.winning.ihs.agentrt.asset.policy.A2uiPolicy;
import com.winning.ihs.agentrt.asset.policy.DbPolicy;
import com.winning.ihs.agentrt.asset.policy.JobPolicy;
import com.winning.ihs.agentrt.asset.policy.McpPolicy;
import com.winning.ihs.agentrt.asset.policy.RestPolicy;
import com.winning.ihs.agentrt.asset.policy.SkillsPolicy;
import com.winning.ihs.agentrt.asset.policy.ToolsPolicy;

import java.util.Map;

/**
 * Agent Info type — mirrors TS agent/agents/AgentInfo.ts 1:1。
 * <p>
 * TS AgentInfo defines the complete agent configuration schema with
 * policy sub-schemas for skills, tools, MCP, and A2UI access control.
 * <p>
 * Policy 子类已拆分为独立文件：
 * ModelConfig, SkillsPolicy, ToolsPolicy, McpPolicy, A2uiPolicy。
 */
public class AgentInfo {

    private String name; // 智能体名称（如 "build"、"plan"、"ask"）
    private String displayName; // 显示名称（支持中英文切换）
    private String description; // 智能体描述说明
    private String mode; // 运行模式（primary 主智能体 / subagent 子智能体 / coordinator 群组主持，不进全局下拉）
    private Boolean native_ = false; // 是否为内置智能体
    private Boolean hidden = false; // 是否在 UI 中隐藏
    private ModelConfig model; // 模型配置（指定 providerID/modelID）
    private String variant; // 模型变体标识
    private String prompt; // 系统提示词
    private Map<String, Object> options = Map.of(); // 扩展选项
    private Integer steps; // 最大推理步数
    private Double temperature; // 生成温度参数
    private Double topP; // top_p 采样参数
    private String color; // UI 显示颜色
    private SkillsPolicy skills; // 技能权限策略
    private A2uiPolicy a2ui; // A2UI 交互权限策略
    private ToolsPolicy tools; // 工具权限策略
    private McpPolicy mcp; // MCP 服务权限策略
    private RestPolicy rest; // REST 资源权限策略
    private DbPolicy dbs; // DB 资源权限策略
    private JobPolicy jobs; // Jobs 资源权限策略
    private Integer maxDepth; // 子智能体最大嵌套深度（null=无限制，0=不可再委派）
    private boolean isDefault = false; // 是否为默认智能体
    private boolean fullAccess = false; // 是否绕过 DgSpacePathGuard 禁入段（内置 build/plan/ask=true）

    public AgentInfo() {
    }

    public String getName() {
        return this.name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDisplayName() {
        return this.displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getDescription() {
        return this.description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getMode() {
        return this.mode;
    }

    public void setMode(String mode) {
        this.mode = mode;
    }

    public Boolean getNative() {
        return this.native_;
    }

    public void setNative(Boolean native_) {
        this.native_ = native_;
    }

    public Boolean getHidden() {
        return this.hidden;
    }

    public void setHidden(Boolean hidden) {
        this.hidden = hidden;
    }

    public ModelConfig getModel() {
        return this.model;
    }

    public void setModel(ModelConfig model) {
        this.model = model;
    }

    public String getVariant() {
        return this.variant;
    }

    public void setVariant(String variant) {
        this.variant = variant;
    }

    public String getPrompt() {
        return this.prompt;
    }

    public void setPrompt(String prompt) {
        this.prompt = prompt;
    }

    public Map<String, Object> getOptions() {
        return this.options;
    }

    public void setOptions(Map<String, Object> options) {
        this.options = options;
    }

    public Integer getSteps() {
        return this.steps;
    }

    public void setSteps(Integer steps) {
        this.steps = steps;
    }

    public Double getTemperature() {
        return this.temperature;
    }

    public void setTemperature(Double temperature) {
        this.temperature = temperature;
    }

    public Double getTopP() {
        return this.topP;
    }

    public void setTopP(Double topP) {
        this.topP = topP;
    }

    public String getColor() {
        return this.color;
    }

    public void setColor(String color) {
        this.color = color;
    }

    public SkillsPolicy getSkills() {
        return this.skills;
    }

    public void setSkills(SkillsPolicy skills) {
        this.skills = skills;
    }

    public A2uiPolicy getA2ui() {
        return this.a2ui;
    }

    public void setA2ui(A2uiPolicy a2ui) {
        this.a2ui = a2ui;
    }

    public ToolsPolicy getTools() {
        return this.tools;
    }

    public void setTools(ToolsPolicy tools) {
        this.tools = tools;
    }

    public McpPolicy getMcp() {
        return this.mcp;
    }

    public void setMcp(McpPolicy mcp) {
        this.mcp = mcp;
    }

    public RestPolicy getRest() {
        return this.rest;
    }

    public void setRest(RestPolicy rest) {
        this.rest = rest;
    }

    public DbPolicy getDbs() {
        return this.dbs;
    }

    public void setDbs(DbPolicy dbs) {
        this.dbs = dbs;
    }

    public JobPolicy getJobs() {
        return this.jobs;
    }

    public void setJobs(JobPolicy jobs) {
        this.jobs = jobs;
    }

    public Integer getMaxDepth() {
        return this.maxDepth;
    }

    public void setMaxDepth(Integer maxDepth) {
        this.maxDepth = maxDepth;
    }

    public boolean isDefault() {
        return this.isDefault;
    }

    public void setDefault(boolean isDefault) {
        this.isDefault = isDefault;
    }

    /** 是否绕过 DgSpacePathGuard 禁入段限制（可访问整个 dgspace，含 .agent）。 */
    public boolean isFullAccess() {
        return this.fullAccess;
    }

    public void setFullAccess(boolean fullAccess) {
        this.fullAccess = fullAccess;
    }

    public static AgentInfoBuilder builder() {
        return new AgentInfoBuilder();
    }
}