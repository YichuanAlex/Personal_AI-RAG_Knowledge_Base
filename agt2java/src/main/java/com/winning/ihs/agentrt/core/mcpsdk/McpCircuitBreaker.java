package com.winning.ihs.agentrt.core.mcpsdk;

import java.time.Instant;

/**
    * MCP 熔断器 — 对每个 MCP Server 维护独立的熔断状态
    * 连续失败 N 次后自动熔断（OPEN），之后的调用快速失败而不等待网络超时
    * 冷却期后进入 HALF_OPEN 允许一次探测调用，探测成功则恢复（CLOSED），失败则重新熔断
    * 参考 L4CompactionCircuitBreaker.java 的 CLOSED/OPEN/HALF_OPEN 模式
    * 状态转换：
    * CLOSED ──连续失败 threshold 次──▶ OPEN
    * OPEN ──冷却 cooldownMs 后──────▶ HALF_OPEN
    * HALF_OPEN ──探测调用成功────────▶ CLOSED
    * HALF_OPEN ──探测调用失败────────▶ OPEN
 */
public class McpCircuitBreaker {

    /** 熔断器状态枚举 */
    public enum State {
        CLOSED,    // 正常放行
        OPEN,      // 熔断中，快速失败
        HALF_OPEN  // 冷却期已过，允许一次探测
    }

    private final String serverName;   // 所属 MCP Server 名称
    private final int threshold;       // 连续失败多少次后熔断（默认 3）
    private final long cooldownMs;     // 熔断冷却时间（默认 60000ms）
    private State state = State.CLOSED;
    private int consecutiveFailures = 0;
    private Instant openedAt;          // 进入 OPEN 状态的时间戳

    public McpCircuitBreaker(String serverName, int threshold, long cooldownMs) {
        this.serverName = serverName;
        this.threshold = threshold;
        this.cooldownMs = cooldownMs;
    }

    /**
        * 检查是否允许本次调用 — 仅检查状态，不计数
        * recordFailure()/recordSuccess() 在工具执行后调用，避免双重计数
     */
    public synchronized boolean allowCall() {
        switch (state) {
            case CLOSED:
                return true;
            case OPEN:
                if (Instant.now().isAfter(openedAt.plusMillis(cooldownMs))) {
                    state = State.HALF_OPEN;
                    return true;  // 冷却期已过，允许一次探测
                }
                return false;     // 熔断中，快速失败
            case HALF_OPEN:
                return false;     // 已有探测在进行中，拒绝其他调用
            default:
                return false;
        }
    }

    /** 工具调用成功 — 重置为 CLOSED 状态 */
    public synchronized void recordSuccess() {
        state = State.CLOSED;
        consecutiveFailures = 0;
        openedAt = null;
    }

    /** 工具调用失败 — 根据当前状态决定是否熔断 */
    public synchronized void recordFailure() {
        consecutiveFailures++;
        if (state == State.HALF_OPEN) {
            // 探测失败，重新熔断
            state = State.OPEN;
            openedAt = Instant.now();
        } else if (state == State.CLOSED && consecutiveFailures >= threshold) {
            // 连续失败达到阈值，触发熔断
            state = State.OPEN;
            openedAt = Instant.now();
        }
    }

    /** 获取当前状态 */
    public State getState() { return state; }

    /** 获取连续失败次数 */
    public int getConsecutiveFailures() { return consecutiveFailures; }

    /** 生成熔断时的错误消息，包含剩余冷却时间 */
    public String getFailureMessage() {
        long remainingMs = openedAt != null
                ? cooldownMs - (Instant.now().toEpochMilli() - openedAt.toEpochMilli())
                : cooldownMs;
        return "MCP server " + serverName
                + " is temporarily unavailable (circuit breaker open, retry in "
                + Math.max(0, remainingMs / 1000) + "s)";
    }
}
