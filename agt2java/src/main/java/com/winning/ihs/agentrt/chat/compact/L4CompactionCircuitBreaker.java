package com.winning.ihs.agentrt.chat.compact;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
    * L4 熔断器 — 连续失败达到上限后跳过 L4 直接进入 L5
    * <p>
    * 状态机：
    * CLOSED   — 正常状态，允许执行 L4
    * OPEN     — 熔断状态，拒绝执行 L4（直接跳 L5）
    * HALF_OPEN — 半开试探状态，允许一次尝试；成功则回 CLOSED，失败则回 OPEN
    * <p>
    * 触发规则：连续失败达到 maxConsecutiveFailures(默认3) 次 → OPEN
    * HALF_OPEN 进入条件：熔断器打开后，下次调用 allow() 时自动进入 HALF_OPEN 试探
 */
public class L4CompactionCircuitBreaker {

    private static final Logger log = LoggerFactory.getLogger(L4CompactionCircuitBreaker.class);

    /** 熔断器状态枚举 */
    public enum CircuitState {
        /** 正常 — 允许执行 */
        CLOSED,
        /** 熔断 — 拒绝执行 */
        OPEN,
        /** 半开 — 试探性允许一次执行 */
        HALF_OPEN
    }

    /** 最大连续失败次数阈值 */
    private final int maxConsecutiveFailures;

    /** 当前连续失败次数 */
    private int consecutiveFailures = 0;

    /** 当前状态 */
    private CircuitState state = CircuitState.CLOSED;

    /**
        * 构造熔断器，默认 maxConsecutiveFailures = 3
     */
    public L4CompactionCircuitBreaker() {
        this(3);
    }

    /**
        * 构造熔断器
        * @param maxConsecutiveFailures 最大连续失败次数阈值
     */
    public L4CompactionCircuitBreaker(int maxConsecutiveFailures) {
        this.maxConsecutiveFailures = maxConsecutiveFailures;
        log.info("[L4-熔断] 熔断器初始化, 阈值={}", maxConsecutiveFailures);
    }

    /**
        * 判断是否允许执行 L4
        * <p>
        * CLOSED → 允许
        * OPEN → 自动转为 HALF_OPEN 并允许（试探）
        * HALF_OPEN → 允许
        * @return true 表示允许执行，false 表示拒绝
     */
    public boolean allow() {
        if (state == CircuitState.CLOSED) {
            return true;
        }

        if (state == CircuitState.OPEN) {
            // 自动转为 HALF_OPEN 试探
            state = CircuitState.HALF_OPEN;
            log.info("[L4-熔断] 状态从 OPEN → HALF_OPEN, 试探性允许一次");
            return true;
        }

        // HALF_OPEN → 允许
        return true;
    }

    /**
        * 记录一次成功，重置计数器并回到 CLOSED 状态
     */
    public void recordSuccess() {
        if (consecutiveFailures > 0 || state != CircuitState.CLOSED) {
            log.info("[L4-熔断] 记录成功, 重置熔断器, 原consecutiveFailures={}, 原state={}",
                    consecutiveFailures, state);
        }
        consecutiveFailures = 0;
        state = CircuitState.CLOSED;
    }

    /**
        * 记录一次失败，计数+1，达到上限则转为 OPEN 状态
        * <p>
        * HALF_OPEN 状态下失败 → 直接回 OPEN
     */
    public void recordFailure() {
        consecutiveFailures++;
        log.warn("[L4-熔断] 记录失败, consecutiveFailures={}, maxConsecutiveFailures={}, state={}",
                consecutiveFailures, maxConsecutiveFailures, state);

        if (state == CircuitState.HALF_OPEN) {
            // 半开状态下失败 → 直接回到 OPEN
            state = CircuitState.OPEN;
            log.warn("[L4-熔断] HALF_OPEN 试探失败, 回到 OPEN");
            return;
        }

        // CLOSED 状态下连续失败达到上限 → OPEN
        if (consecutiveFailures >= maxConsecutiveFailures) {
            state = CircuitState.OPEN;
            log.warn("[L4-熔断] 熔断器打开! consecutiveFailures={} >= maxConsecutiveFailures={}",
                    consecutiveFailures, maxConsecutiveFailures);
        }
    }

    /**
        * 获取当前状态
        * @return 熔断器状态
     */
    public CircuitState getState() {
        return state;
    }

    /**
        * 获取当前连续失败次数
        * @return 连续失败次数
     */
    public int getConsecutiveFailures() {
        return consecutiveFailures;
    }

    /**
        * 手动重置为 CLOSED 状态（清零计数）
     */
    public void reset() {
        log.info("[L4-熔断] 手动重置熔断器");
        consecutiveFailures = 0;
        state = CircuitState.CLOSED;
    }
}