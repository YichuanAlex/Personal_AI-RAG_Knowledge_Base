package com.winning.ihs.agentrt.core.config;

import java.util.*;

/**
    * AgentRT 配置 — 统一持有运行时配置和环境变量开关
    * Spring 启动后由 {@link PropertiesConfigurationBinder} 从 {@code agentrt.*} 绑定；
    * 动态环境变量（运行时可能变化的）通过 getter 方法实时读取
 */
public class AgentRTProp {

    public static final AgentRTProp INSTANCE = createEmpty(); // 全局单例；Spring 启动后由 PropertiesConfigurationBinder 填充

    // ===== YAML 配置字段 =====

    private String rootDir = ".run"; // 运行时根目录（统一派生 data/logs 等子路径）
    private ServerConfig server = new ServerConfig(); // HTTP 服务器配置
    private Map<String, DatasourceConfig> datasources = new LinkedHashMap<>(); // 数据源配置映射（按名称索引）
    private DeploymentConfig deployment = new DeploymentConfig(); // 部署模式配置（兼容，由 store 同步）
    private StoreConfig store = new StoreConfig(); // 主存储后端：db | disk
    private MemoryConfig memory = new MemoryConfig(); // 长期记忆配置
    private CompactionConfig compaction = new CompactionConfig(); // 上下文压缩配置
    private StabilityConfig stability = new StabilityConfig(); // 稳定性超时配置
    private UiConfig ui = new UiConfig(); // UI 展示配置
    private List<String> enabledProviders = List.of(); // 已启用的 Provider ID 列表
    private Map<String, ProviderConfig> provider = new LinkedHashMap<>(); // Provider 配置映射
    private Map<String, McpConfig> mcp = new LinkedHashMap<>(); // MCP 服务器配置映射
    private String defaultAgent = "ask"; // 默认 Agent 名称
    private Map<String, AgentConfig> agent = new LinkedHashMap<>(); // Agent 配置映射
    private PermissionConfig permission = new PermissionConfig(); // 权限配置
    private List<BundleConfig> bundles = List.of(); // Bundle 配置列表
    private ToolsConfig tools = new ToolsConfig(); // 工具开关配置
    private SkillsConfig skills = new SkillsConfig(); // Skills 配置
    private LogsConfig logs = new LogsConfig(); // 日志配置
    private JobEnabledConfig job = new JobEnabledConfig(); // 定时任务配置
    private AvatarConfig avatar = new AvatarConfig(); // 数字分身配置
    private DgSpaceConfig dgSpace = new DgSpaceConfig(); // 数字空间配置
    private String model; // 默认主模型名称
    private String smallModel; // 默认小模型名称（用于轻量任务）
    private String language = "en"; // 系统语言设置
    private int mcpSearchThreshold = 30; // MCP 工具数 >= 该阈值时启用搜索模式（mcp_search）
    private int cliSearchThreshold = 30; // CLI 工具数 >= 该阈值时启用搜索模式（cli_search + cli_tool）
    private RestConfig rest = new RestConfig(); // Akso REST Catalog 与调用配置

    // ===== 环境变量字段（包级可见，由 PropertiesConfigurationBinder 经 ExtendedConfigBinder 赋值） =====

    boolean experimental; // 实验性功能开关（来自环境变量 AGENTRT_EXPERIMENTAL）
    boolean lspTool; // LSP 工具开关（来自环境变量 AGENTRT_EXPERIMENTAL_LSP_TOOL）

    private AgentRTProp() {
    }

    private static AgentRTProp createEmpty() {
        return new AgentRTProp();
    }

    /**
     * Spring {@link com.winning.ihs.agentrt.autoconfigure.AgentRTProperties} 启动后覆盖 legacy 字段。
     * 过渡期使用，待全库移除 {@link #INSTANCE} 静态访问后可删除。
     */
    public void applyFromSpring(com.winning.ihs.agentrt.autoconfigure.AgentRTProperties spring) {
        if (spring == null) {
            return;
        }
        if (spring.getRootDir() != null && !spring.getRootDir().isBlank()) {
            this.rootDir = spring.getRootDir();
        }
        if (spring.getStore() != null && !spring.getStore().isBlank()) {
            this.store.setMode(spring.getStore());
        }
    }

    // ===== YAML 配置 Getters & Setters =====

    public String getRootDir() { return rootDir; }
    public void setRootDir(String rootDir) { this.rootDir = rootDir; }
    public ServerConfig getServer() { return server; }
    public Map<String, DatasourceConfig> getDatasources() { return datasources; }
    public DeploymentConfig getDeployment() { return deployment; }
    public StoreConfig getStore() { return store; }
    public MemoryConfig getMemory() { return memory; }
    public CompactionConfig getCompaction() { return compaction; }
    public StabilityConfig getStability() { return stability; }
    public UiConfig getUi() { return ui; }
    public List<String> getEnabledProviders() { return enabledProviders; }
    public void setEnabledProviders(List<String> enabledProviders) { this.enabledProviders = enabledProviders; }
    public Map<String, ProviderConfig> getProvider() { return provider; }
    public Map<String, McpConfig> getMcp() { return mcp; }
    public String getDefaultAgent() { return defaultAgent; }
    public void setDefaultAgent(String defaultAgent) { this.defaultAgent = defaultAgent; }
    public Map<String, AgentConfig> getAgent() { return agent; }
    public void setAgent(Map<String, AgentConfig> agent) { this.agent = agent; }
    public PermissionConfig getPermission() { return permission; }
    public void setPermission(PermissionConfig permission) { this.permission = permission; }
    public List<BundleConfig> getBundles() { return bundles; }
    public void setBundles(List<BundleConfig> bundles) { this.bundles = bundles; }
    public ToolsConfig getTools() { return tools; }
    public SkillsConfig getSkills() { return skills; }
    public void setSkills(SkillsConfig skills) { this.skills = skills; }
    public LogsConfig getLogs() { return logs; }
    public JobEnabledConfig getJob() { return job; }
    public AvatarConfig getAvatar() { return avatar; }
    public DgSpaceConfig getDgSpace() { return dgSpace; }
    public void setDgSpace(DgSpaceConfig dgSpace) { this.dgSpace = dgSpace; }
    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }
    public String getSmallModel() { return smallModel; }
    public void setSmallModel(String smallModel) { this.smallModel = smallModel; }
    public String getLanguage() { return language; }
    public void setLanguage(String language) { this.language = language; }
    public int getMcpSearchThreshold() { return mcpSearchThreshold; }
    public void setMcpSearchThreshold(int mcpSearchThreshold) { this.mcpSearchThreshold = mcpSearchThreshold; }
    public int getCliSearchThreshold() { return cliSearchThreshold; }
    public void setCliSearchThreshold(int cliSearchThreshold) { this.cliSearchThreshold = cliSearchThreshold; }
    public RestConfig getRest() { return rest; }
    public void setRest(RestConfig rest) { this.rest = rest != null ? rest : new RestConfig(); }
    public boolean isRestEnabled() { return rest.isEnabled(); }
    public int getRestSearchThreshold() { return rest.getSearchThreshold(); }
    public int getRestCallTimeoutMs() { return rest.getCallTimeoutMs(); }

    // ===== 环境变量 Getters（仅保留实际被外部调用的） =====

    public boolean isExperimental() { return experimental; }
    public boolean isLspTool() { return lspTool; }

    // ===== 动态环境变量 getter（运行时再读 env） =====

    /** 获取客户端类型标识 — 从环境变量 AGENTRT_CLIENT 读取，默认为 cli */
    public String getAgentrtClient() {
        String value = System.getenv("AGENTRT_CLIENT"); // 读取运行时环境变量
        return value != null ? value : "cli"; // 未设置时默认返回 cli
    }
}