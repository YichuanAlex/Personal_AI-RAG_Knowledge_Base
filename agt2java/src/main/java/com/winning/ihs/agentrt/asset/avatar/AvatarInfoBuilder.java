package com.winning.ihs.agentrt.asset.avatar;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.agent.ModelConfig;
import com.winning.ihs.agentrt.asset.policy.A2uiPolicy;
import com.winning.ihs.agentrt.asset.policy.DbPolicy;
import com.winning.ihs.agentrt.asset.policy.JobPolicy;
import com.winning.ihs.agentrt.asset.policy.McpPolicy;
import com.winning.ihs.agentrt.asset.policy.RestPolicy;
import com.winning.ihs.agentrt.asset.policy.SkillsPolicy;
import com.winning.ihs.agentrt.asset.policy.ToolsPolicy;

import java.util.List;
import java.util.Map;

/** {@link AvatarInfo} 构建器。 */
public class AvatarInfoBuilder {

    private String name;
    private String displayName;
    private String description;
    private String mode;
    private Boolean native_;
    private Boolean hidden;
    private ModelConfig model;
    private String variant;
    private String prompt;
    private Map<String, Object> options;
    private Integer steps;
    private Double temperature;
    private Double topP;
    private String color;
    private SkillsPolicy skills;
    private A2uiPolicy a2ui;
    private ToolsPolicy tools;
    private McpPolicy mcp;
    private RestPolicy rest;
    private DbPolicy dbs;
    private JobPolicy jobs;
    private Integer maxDepth;

    private String userId;
    private String instanceId;
    private String instanceName;
    private String avatarDir;
    private String workspaceRoot;
    private Map<String, Object> appearance;
    private String avatarUrl;
    private Map<String, Object> voice;
    private List<Object> knowledgeBindings;

    public AvatarInfoBuilder name(String name) { this.name = name; return this; }
    public AvatarInfoBuilder displayName(String displayName) { this.displayName = displayName; return this; }
    public AvatarInfoBuilder description(String description) { this.description = description; return this; }
    public AvatarInfoBuilder mode(String mode) { this.mode = mode; return this; }
    public AvatarInfoBuilder native_(Boolean native_) { this.native_ = native_; return this; }
    public AvatarInfoBuilder hidden(Boolean hidden) { this.hidden = hidden; return this; }
    public AvatarInfoBuilder model(ModelConfig model) { this.model = model; return this; }
    public AvatarInfoBuilder variant(String variant) { this.variant = variant; return this; }
    public AvatarInfoBuilder prompt(String prompt) { this.prompt = prompt; return this; }
    public AvatarInfoBuilder options(Map<String, Object> options) { this.options = options; return this; }
    public AvatarInfoBuilder steps(Integer steps) { this.steps = steps; return this; }
    public AvatarInfoBuilder temperature(Double temperature) { this.temperature = temperature; return this; }
    public AvatarInfoBuilder topP(Double topP) { this.topP = topP; return this; }
    public AvatarInfoBuilder color(String color) { this.color = color; return this; }
    public AvatarInfoBuilder skills(SkillsPolicy skills) { this.skills = skills; return this; }
    public AvatarInfoBuilder a2ui(A2uiPolicy a2ui) { this.a2ui = a2ui; return this; }
    public AvatarInfoBuilder tools(ToolsPolicy tools) { this.tools = tools; return this; }
    public AvatarInfoBuilder mcp(McpPolicy mcp) { this.mcp = mcp; return this; }
    public AvatarInfoBuilder rest(RestPolicy rest) { this.rest = rest; return this; }
    public AvatarInfoBuilder dbs(DbPolicy dbs) { this.dbs = dbs; return this; }
    public AvatarInfoBuilder jobs(JobPolicy jobs) { this.jobs = jobs; return this; }
    public AvatarInfoBuilder maxDepth(Integer maxDepth) { this.maxDepth = maxDepth; return this; }

    public AvatarInfoBuilder userId(String userId) { this.userId = userId; return this; }
    public AvatarInfoBuilder instanceId(String instanceId) { this.instanceId = instanceId; return this; }
    public AvatarInfoBuilder instanceName(String instanceName) { this.instanceName = instanceName; return this; }
    public AvatarInfoBuilder avatarDir(String avatarDir) { this.avatarDir = avatarDir; return this; }
    public AvatarInfoBuilder workspaceRoot(String workspaceRoot) { this.workspaceRoot = workspaceRoot; return this; }
    public AvatarInfoBuilder appearance(Map<String, Object> appearance) { this.appearance = appearance; return this; }
    public AvatarInfoBuilder avatarUrl(String avatarUrl) { this.avatarUrl = avatarUrl; return this; }
    public AvatarInfoBuilder voice(Map<String, Object> voice) { this.voice = voice; return this; }
    public AvatarInfoBuilder knowledgeBindings(List<Object> knowledgeBindings) {
        this.knowledgeBindings = knowledgeBindings;
        return this;
    }

    /** 从已解析的 agent 配置补全 agent 侧字段（loader 复用）。 */
    public AvatarInfoBuilder fromAgent(AgentInfo agent) {
        if (agent == null) return this;
        this.name = agent.getName();
        this.displayName = agent.getDisplayName();
        this.description = agent.getDescription();
        this.mode = agent.getMode();
        this.native_ = agent.getNative();
        this.hidden = agent.getHidden();
        this.model = agent.getModel();
        this.variant = agent.getVariant();
        this.prompt = agent.getPrompt();
        this.options = agent.getOptions();
        this.steps = agent.getSteps();
        this.temperature = agent.getTemperature();
        this.topP = agent.getTopP();
        this.color = agent.getColor();
        this.skills = agent.getSkills();
        this.a2ui = agent.getA2ui();
        this.tools = agent.getTools();
        this.mcp = agent.getMcp();
        this.rest = agent.getRest();
        this.dbs = agent.getDbs();
        this.jobs = agent.getJobs();
        this.maxDepth = agent.getMaxDepth();
        return this;
    }

    public AvatarInfo build() {
        AvatarInfo info = new AvatarInfo();
        info.setName(name);
        info.setDisplayName(displayName);
        info.setDescription(description);
        info.setMode(mode);
        info.setNative(native_);
        info.setHidden(hidden);
        info.setModel(model);
        info.setVariant(variant);
        info.setPrompt(prompt);
        info.setOptions(options);
        info.setSteps(steps);
        info.setTemperature(temperature);
        info.setTopP(topP);
        info.setColor(color);
        info.setSkills(skills);
        info.setA2ui(a2ui);
        info.setTools(tools);
        info.setMcp(mcp);
        info.setRest(rest);
        info.setDbs(dbs);
        info.setJobs(jobs);
        info.setMaxDepth(maxDepth);

        info.setUserId(userId);
        info.setInstanceId(instanceId != null ? instanceId : name);
        info.setInstanceName(instanceName);
        info.setAvatarDir(avatarDir);
        info.setWorkspaceRoot(workspaceRoot);
        info.setAppearance(appearance);
        info.setAvatarUrl(avatarUrl);
        info.setVoice(voice);
        info.setKnowledgeBindings(knowledgeBindings);
        info.syncAvatarOptions();
        return info;
    }
}
