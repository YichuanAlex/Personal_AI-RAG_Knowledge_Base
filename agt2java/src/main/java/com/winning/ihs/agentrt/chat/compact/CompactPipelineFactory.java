package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.CompactionConfig;

import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;

/**
    * CompactionPipeline 工厂 — 按 sessionId 创建带有独立熔断器的管道实例
    * <p>
    * L1-L5 处理器和辅助组件（OverflowDetector、PostCompactRecovery、CompactionQualityChecker）
    * 无状态，每次 create() 新建即可
    * L4CompactionCircuitBreaker 有状态（记录连续失败次数），按 sessionId 独立维护
 */
@Component
public class CompactPipelineFactory {

    private final ConcurrentHashMap<String, L4CompactionCircuitBreaker> breakers = new ConcurrentHashMap<>();

    /**
        * 为指定 session 创建 CompactionPipeline 实例
        * 同一 sessionId 重复调用会复用已有的熔断器，处理器则每次新建
        * @param sessionId 会话 ID
        * @return 新的 CompactionPipeline 实例
     */
    public CompactPipeline create(String sessionId) {
        CompactionConfig config = AgentRTProp.INSTANCE.getCompaction();

        // 熔断器按 session 独立维护（有状态）
        L4CompactionCircuitBreaker breaker = breakers.computeIfAbsent(
                sessionId, k -> new L4CompactionCircuitBreaker(
                        config.getAutoCompact().getMaxConsecutiveFailures()));

        // 各处理器无状态，每次新建
        L1ToolBudgetHandler l1 = new L1ToolBudgetHandler();
        L2SnipCompact l2 = new L2SnipCompact(
                config.getSnip(),
                config.getToolBudget().getProtectedTools());
        L3MicroCompact l3 = new L3MicroCompact(config.getMicro());
        L4AutoCompactHandler l4 = new L4AutoCompactHandler(breaker);
        L5PtlEmergencyHandler l5 = new L5PtlEmergencyHandler();
        PostCompactRecovery recovery = new PostCompactRecovery();
        CompactQualityChecker quality = new CompactQualityChecker();
        OverflowDetector overflow = new OverflowDetector();

        return new CompactPipeline(l1, l2, l3, l4, breaker, l5, recovery, quality, overflow);
    }

    /**
        * 清理指定 session 的熔断器
        * 在 session 结束时调用，避免内存泄漏
        * @param sessionId 会话 ID
     */
    public void removeSession(String sessionId) {
        breakers.remove(sessionId);
    }
}
