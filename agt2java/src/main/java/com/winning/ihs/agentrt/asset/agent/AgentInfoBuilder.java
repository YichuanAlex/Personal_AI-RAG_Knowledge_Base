package com.winning.ihs.agentrt.asset.agent;

import com.winning.ihs.agentrt.asset.policy.A2uiPolicy;
import com.winning.ihs.agentrt.asset.policy.McpPolicy;
import com.winning.ihs.agentrt.asset.policy.SkillsPolicy;
import com.winning.ihs.agentrt.asset.policy.ToolsPolicy;

import java.util.Map;

/**
 * AgentInfo Builder — 从 AgentInfo.java 中拆出。
 *
 * 字段类型使用独立文件中的类（ModelConfig, SkillsPolicy, ToolsPolicy, McpPolicy, A2uiPolicy）。
 */
public class AgentInfoBuilder {

    private String name; // 智能体名称
    private String displayName; // 显示名称
    private String description; // 描述说明
    private String mode; // 运行模式
    private Boolean native_; // 是否内置智能体
    private Boolean hidden; // 是否隐藏
    private ModelConfig model; // 模型配置
    private String variant; // 模型变体
    private String prompt; // 系统提示词
    private Map<String, Object> options; // 扩展选项
    private Integer steps; // 最大推理步数
    private Double temperature; // 生成温度
    private Double topP; // top_p 采样参数
    private String color; // UI 颜色
    private SkillsPolicy skills; // 技能权限策略
    private A2uiPolicy a2ui; // A2UI 权限策略
    private ToolsPolicy tools; // 工具权限策略
    private McpPolicy mcp; // MCP 权限策略
    private Integer maxDepth; // 子智能体最大嵌套深度
    private boolean fullAccess; // 是否绕过 DgSpacePathGuard 禁入段

    public AgentInfoBuilder name(String name) { this.name = name; return this; }
    public AgentInfoBuilder displayName(String displayName) { this.displayName = displayName; return this; }
    public AgentInfoBuilder description(String description) { this.description = description; return this; }
    public AgentInfoBuilder mode(String mode) { this.mode = mode; return this; }
    public AgentInfoBuilder native_(Boolean native_) { this.native_ = native_; return this; }
    public AgentInfoBuilder hidden(Boolean hidden) { this.hidden = hidden; return this; }
    public AgentInfoBuilder model(ModelConfig model) { this.model = model; return this; }
    public AgentInfoBuilder variant(String variant) { this.variant = variant; return this; }
    public AgentInfoBuilder prompt(String prompt) { this.prompt = prompt; return this; }
    public AgentInfoBuilder options(Map<String, Object> options) { this.options = options; return this; }
    public AgentInfoBuilder steps(Integer steps) { this.steps = steps; return this; }
    public AgentInfoBuilder temperature(Double temperature) { this.temperature = temperature; return this; }
    public AgentInfoBuilder topP(Double topP) { this.topP = topP; return this; }
    public AgentInfoBuilder color(String color) { this.color = color; return this; }
    public AgentInfoBuilder skills(SkillsPolicy skills) { this.skills = skills; return this; }
    public AgentInfoBuilder a2ui(A2uiPolicy a2ui) { this.a2ui = a2ui; return this; }
    public AgentInfoBuilder tools(ToolsPolicy tools) { this.tools = tools; return this; }
    public AgentInfoBuilder mcp(McpPolicy mcp) { this.mcp = mcp; return this; }
    public AgentInfoBuilder maxDepth(Integer maxDepth) { this.maxDepth = maxDepth; return this; }
    public AgentInfoBuilder fullAccess(boolean fullAccess) { this.fullAccess = fullAccess; return this; }
    public AgentInfo build() { // 构建 AgentInfo 实例并设置所有字段
        AgentInfo ai = new AgentInfo();
        ai.setName(name); ai.setDisplayName(displayName); ai.setDescription(description); ai.setMode(mode);
        ai.setNative(native_); ai.setHidden(hidden); ai.setModel(model);
        ai.setVariant(variant); ai.setPrompt(prompt); ai.setOptions(options);
        ai.setSteps(steps); ai.setTemperature(temperature); ai.setTopP(topP);
        ai.setColor(color); ai.setSkills(skills); ai.setA2ui(a2ui);
        ai.setTools(tools); ai.setMcp(mcp); ai.setMaxDepth(maxDepth);
        ai.setFullAccess(fullAccess);
        return ai;
    }

    public Boolean getNative_() { return native_; } // 获取 native_ 标记（用于 Builder 间传递）
    public Map<String, Object> getOptions() { return options; } // 获取扩展选项
}