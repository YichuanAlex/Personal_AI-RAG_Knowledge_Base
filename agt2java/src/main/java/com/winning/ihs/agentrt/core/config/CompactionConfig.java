package com.winning.ihs.agentrt.core.config;

import java.util.List;
import java.util.Set;

/**
 * 上下文压缩配置 — 控制对话历史自动压缩与裁剪行为。
 * 镜像 TS ConfigInfoCompaction，并扩展为完整的五层管道配置。
 *
 * 配置层级:
 *   overflow     — 溢出检测阈值（入口 A/B）
 *   toolBudget   — L1 工具结果预算
 *   snip         — L2 逐条截断
 *   micro        — L3 微压缩
 *   autoCompact  — L4 自动摘要
 *   emergency    — L5 紧急降级
 *   recovery     — 恢复管道
 *   quality      — 质量校验
 */
public class CompactionConfig {

    // ===== 基础开关 =====
    private boolean auto = true;
    private boolean prune = true;
    private boolean usePipeline = true;  // 是否使用新的五层压缩管道（灰度已结束，默认开启）
    private MemoryFlushConfig memoryFlush = new MemoryFlushConfig();

    // ===== 溢出检测 =====
    private OverflowConfig overflow = new OverflowConfig();

    // ===== L1 工具结果预算 =====
    private ToolBudgetConfig toolBudget = new ToolBudgetConfig();

    // ===== L2 逐条截断 =====
    private SnipConfig snip = new SnipConfig();

    // ===== L3 微压缩 =====
    private MicroConfig micro = new MicroConfig();

    // ===== L4 自动摘要 =====
    private AutoCompactConfig autoCompact = new AutoCompactConfig();

    // ===== L5 紧急降级 =====
    private EmergencyConfig emergency = new EmergencyConfig();

    // ===== 恢复管道 =====
    private RecoveryConfig recovery = new RecoveryConfig();

    // ===== 质量校验 =====
    private QualityConfig quality = new QualityConfig();

    // ===== getters / setters =====

    public boolean isAuto() { return auto; }
    public void setAuto(boolean auto) { this.auto = auto; }

    public boolean isPrune() { return prune; }
    public void setPrune(boolean prune) { this.prune = prune; }

    public boolean isUsePipeline() { return usePipeline; }
    public void setUsePipeline(boolean usePipeline) { this.usePipeline = usePipeline; }

    public MemoryFlushConfig getMemoryFlush() { return memoryFlush; }
    public void setMemoryFlush(MemoryFlushConfig memoryFlush) { this.memoryFlush = memoryFlush; }

    public OverflowConfig getOverflow() { return overflow; }
    public void setOverflow(OverflowConfig overflow) { this.overflow = overflow; }

    public ToolBudgetConfig getToolBudget() { return toolBudget; }
    public void setToolBudget(ToolBudgetConfig toolBudget) { this.toolBudget = toolBudget; }

    public SnipConfig getSnip() { return snip; }
    public void setSnip(SnipConfig snip) { this.snip = snip; }

    public MicroConfig getMicro() { return micro; }
    public void setMicro(MicroConfig micro) { this.micro = micro; }

    public AutoCompactConfig getAutoCompact() { return autoCompact; }
    public void setAutoCompact(AutoCompactConfig autoCompact) { this.autoCompact = autoCompact; }

    public EmergencyConfig getEmergency() { return emergency; }
    public void setEmergency(EmergencyConfig emergency) { this.emergency = emergency; }

    public RecoveryConfig getRecovery() { return recovery; }
    public void setRecovery(RecoveryConfig recovery) { this.recovery = recovery; }

    public QualityConfig getQuality() { return quality; }
    public void setQuality(QualityConfig quality) { this.quality = quality; }

    // ===== 嵌套配置类 =====

    /** 内存刷盘子配置 */
    public static class MemoryFlushConfig {
        private boolean enabled = false;
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
    }

    /** 溢出检测阈值配置 — 控制入口 A/B 的触发条件 */
    public static class OverflowConfig {
        private double preCheckRatio = 0.80;    // 入口A: Turn开始前检测，模型窗口×80%
        private double postCheckRatio = 0.85;   // 入口B: Turn完成后检测，模型窗口×85%

        public double getPreCheckRatio() { return preCheckRatio; }
        public void setPreCheckRatio(double preCheckRatio) { this.preCheckRatio = preCheckRatio; }
        public double getPostCheckRatio() { return postCheckRatio; }
        public void setPostCheckRatio(double postCheckRatio) { this.postCheckRatio = postCheckRatio; }
    }

    /** L1 工具结果预算配置 — 控制单工具结果的最大尺寸 */
    public static class ToolBudgetConfig {
        // 真实模型评估（S5）显示 0.30/400k 红线过松导致 L1 形同虚设，收紧为 0.10/60k
        private double maxResultRatio = 0.10;        // 单工具结果占窗口最大比例
        private int maxResultChars = 60000;          // 单工具结果字符上限（≈15k token）
        private int aggregateMaxChars = 200000;      // 单消息聚合字符上限
        private int inlinePreviewChars = 2000;       // 磁盘持久化时的内联预览字符数
        private Set<String> protectedTools = Set.of("skill"); // 受保护不截断的工具

        public double getMaxResultRatio() { return maxResultRatio; }
        public void setMaxResultRatio(double maxResultRatio) { this.maxResultRatio = maxResultRatio; }
        public int getMaxResultChars() { return maxResultChars; }
        public void setMaxResultChars(int maxResultChars) { this.maxResultChars = maxResultChars; }
        public int getAggregateMaxChars() { return aggregateMaxChars; }
        public void setAggregateMaxChars(int aggregateMaxChars) { this.aggregateMaxChars = aggregateMaxChars; }
        public int getInlinePreviewChars() { return inlinePreviewChars; }
        public void setInlinePreviewChars(int inlinePreviewChars) { this.inlinePreviewChars = inlinePreviewChars; }
        public Set<String> getProtectedTools() { return protectedTools; }
        public void setProtectedTools(Set<String> protectedTools) { this.protectedTools = protectedTools; }
    }

    /** L2 逐条截断配置 — 控制单条消息的裁剪策略 */
    public static class SnipConfig {
        private double softTrimThreshold = 0.30;     // 软裁剪: 工具结果占消息比例30%触发
        private double hardTrimThreshold = 0.50;     // 硬清除: 工具结果占消息比例≥50%触发
        private int headTailChars = 1500;            // 软裁剪时 head/tail 各保留字符数
        private int hardTrimKeepChars = 200;         // 硬清除时保留头部字符数（保事实，见保真度评估）
        private int protectedRecent = 3;             // 保护最近 N 条 assistant 消息不裁剪
        private int cacheTtlMinutes = 5;             // 缓存 TTL 阈值（分钟），低于此不裁剪

        public double getSoftTrimThreshold() { return softTrimThreshold; }
        public void setSoftTrimThreshold(double softTrimThreshold) { this.softTrimThreshold = softTrimThreshold; }
        public double getHardTrimThreshold() { return hardTrimThreshold; }
        public void setHardTrimThreshold(double hardTrimThreshold) { this.hardTrimThreshold = hardTrimThreshold; }
        public int getHeadTailChars() { return headTailChars; }
        public void setHeadTailChars(int headTailChars) { this.headTailChars = headTailChars; }
        public int getHardTrimKeepChars() { return hardTrimKeepChars; }
        public void setHardTrimKeepChars(int hardTrimKeepChars) { this.hardTrimKeepChars = hardTrimKeepChars; }
        public int getProtectedRecent() { return protectedRecent; }
        public void setProtectedRecent(int protectedRecent) { this.protectedRecent = protectedRecent; }
        public int getCacheTtlMinutes() { return cacheTtlMinutes; }
        public void setCacheTtlMinutes(int cacheTtlMinutes) { this.cacheTtlMinutes = cacheTtlMinutes; }
    }

    /** L3 微压缩配置 — 时间/计数双重触发 */
    public static class MicroConfig {
        private int gapThresholdMinutes = 60;        // 时间触发: 无 assistant 消息间隔分钟
        private int compactableThreshold = 10;       // 计数触发: 可 compact 工具数阈值（提高以减少误触发）
        private int keepCompactable = 5;             // 保留最近 N 条 compactable 结果

        public int getGapThresholdMinutes() { return gapThresholdMinutes; }
        public void setGapThresholdMinutes(int gapThresholdMinutes) { this.gapThresholdMinutes = gapThresholdMinutes; }
        public int getCompactableThreshold() { return compactableThreshold; }
        public void setCompactableThreshold(int compactableThreshold) { this.compactableThreshold = compactableThreshold; }
        public int getKeepCompactable() { return keepCompactable; }
        public void setKeepCompactable(int keepCompactable) { this.keepCompactable = keepCompactable; }
    }

    /** L4 自动摘要配置 — 控制 LLM 摘要生成策略 */
    public static class AutoCompactConfig {
        private double summaryRatio = 0.70;           // 前 70% 消息→摘要
        private double adaptiveMinChunkRatio = 0.15;  // 自适应分割最小 chunk 比例
        private double maxMessageRatio = 0.10;         // 平均消息占比>此值则缩小 chunk ratio
        private int tailProtection = 20;               // 最近 N 条始终保护不参与分割
        private int maxConsecutiveFailures = 3;        // 熔断器: L4 连续失败次数上限
        private int autoCompactBuffer = 13000;         // 摘要后预留 token buffer
        private int maxCharsPerSummaryMsg = 500;       // 规则 fallback：每条消息在摘要中最多保留字符数
        private boolean useLlmSummary = true;          // 是否调用 CompactionAgent LLM 摘要
        private boolean useStructuralFallback = false; // fallback 时使用 SummaryGenerator 结构化摘要
        private long llmTimeoutMs = 30000;             // LLM 摘要业务超时（毫秒），超时降级规则摘要
        private int factCarryMaxChars = 4000;          // 链式压缩时历史关键事实段最大字符数

        public double getSummaryRatio() { return summaryRatio; }
        public void setSummaryRatio(double summaryRatio) { this.summaryRatio = summaryRatio; }
        public double getAdaptiveMinChunkRatio() { return adaptiveMinChunkRatio; }
        public void setAdaptiveMinChunkRatio(double adaptiveMinChunkRatio) { this.adaptiveMinChunkRatio = adaptiveMinChunkRatio; }
        public double getMaxMessageRatio() { return maxMessageRatio; }
        public void setMaxMessageRatio(double maxMessageRatio) { this.maxMessageRatio = maxMessageRatio; }
        public int getTailProtection() { return tailProtection; }
        public void setTailProtection(int tailProtection) { this.tailProtection = tailProtection; }
        public int getMaxConsecutiveFailures() { return maxConsecutiveFailures; }
        public void setMaxConsecutiveFailures(int maxConsecutiveFailures) { this.maxConsecutiveFailures = maxConsecutiveFailures; }
        public int getAutoCompactBuffer() { return autoCompactBuffer; }
        public void setAutoCompactBuffer(int autoCompactBuffer) { this.autoCompactBuffer = autoCompactBuffer; }
        public int getMaxCharsPerSummaryMsg() { return maxCharsPerSummaryMsg; }
        public void setMaxCharsPerSummaryMsg(int maxCharsPerSummaryMsg) { this.maxCharsPerSummaryMsg = maxCharsPerSummaryMsg; }
        public boolean isUseLlmSummary() { return useLlmSummary; }
        public void setUseLlmSummary(boolean useLlmSummary) { this.useLlmSummary = useLlmSummary; }
        public boolean isUseStructuralFallback() { return useStructuralFallback; }
        public void setUseStructuralFallback(boolean useStructuralFallback) { this.useStructuralFallback = useStructuralFallback; }
        public long getLlmTimeoutMs() { return llmTimeoutMs; }
        public void setLlmTimeoutMs(long llmTimeoutMs) { this.llmTimeoutMs = llmTimeoutMs; }
        public int getFactCarryMaxChars() { return factCarryMaxChars; }
        public void setFactCarryMaxChars(int factCarryMaxChars) { this.factCarryMaxChars = factCarryMaxChars; }
    }

    /** L5 紧急降级配置 — PTL 错误后的应急处理 */
    public static class EmergencyConfig {
        private int foldThresholdChars = 5000;       // 超过此字符数的文本块折叠
        private int keepEmergency = 5;                // 紧急模式保留最近 N 条消息
        private double ptlRetryDiscardRatio = 0.20;   // PTL 重试每次丢弃最旧比例
        private int ptlMaxRetries = 3;                // PTL 重试最大次数

        public int getFoldThresholdChars() { return foldThresholdChars; }
        public void setFoldThresholdChars(int foldThresholdChars) { this.foldThresholdChars = foldThresholdChars; }
        public int getKeepEmergency() { return keepEmergency; }
        public void setKeepEmergency(int keepEmergency) { this.keepEmergency = keepEmergency; }
        public double getPtlRetryDiscardRatio() { return ptlRetryDiscardRatio; }
        public void setPtlRetryDiscardRatio(double ptlRetryDiscardRatio) { this.ptlRetryDiscardRatio = ptlRetryDiscardRatio; }
        public int getPtlMaxRetries() { return ptlMaxRetries; }
        public void setPtlMaxRetries(int ptlMaxRetries) { this.ptlMaxRetries = ptlMaxRetries; }
    }

    /** 恢复管道配置 — Post-Compact 五步恢复 */
    public static class RecoveryConfig {
        private int maxFiles = 5;                     // 文件恢复最大文件数
        private int fileMaxTokens = 5000;             // 单文件最大 tokens
        private int fileTotalBudget = 50000;          // 文件恢复总 token 预算
        private int maxSkills = 5;                    // Skill 恢复最大数
        private int skillMaxTokens = 5000;            // 单 Skill 最大 tokens
        private int skillTotalBudget = 25000;         // Skill 恢复总 token 预算
        private int memorySearchCount = 5;            // 记忆搜索条数

        public int getMaxFiles() { return maxFiles; }
        public void setMaxFiles(int maxFiles) { this.maxFiles = maxFiles; }
        public int getFileMaxTokens() { return fileMaxTokens; }
        public void setFileMaxTokens(int fileMaxTokens) { this.fileMaxTokens = fileMaxTokens; }
        public int getFileTotalBudget() { return fileTotalBudget; }
        public void setFileTotalBudget(int fileTotalBudget) { this.fileTotalBudget = fileTotalBudget; }
        public int getMaxSkills() { return maxSkills; }
        public void setMaxSkills(int maxSkills) { this.maxSkills = maxSkills; }
        public int getSkillMaxTokens() { return skillMaxTokens; }
        public void setSkillMaxTokens(int skillMaxTokens) { this.skillMaxTokens = skillMaxTokens; }
        public int getSkillTotalBudget() { return skillTotalBudget; }
        public void setSkillTotalBudget(int skillTotalBudget) { this.skillTotalBudget = skillTotalBudget; }
        public int getMemorySearchCount() { return memorySearchCount; }
        public void setMemorySearchCount(int memorySearchCount) { this.memorySearchCount = memorySearchCount; }
    }

    /** 质量校验配置 — 四项校验标准 */
    public static class QualityConfig {
        private double keywordCoverageRatio = 0.50;   // 关键意图关键词覆盖率阈值

        public double getKeywordCoverageRatio() { return keywordCoverageRatio; }
        public void setKeywordCoverageRatio(double keywordCoverageRatio) { this.keywordCoverageRatio = keywordCoverageRatio; }
    }
}