package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.core.config.CompactionConfig;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.msg.core.ChatMessage;

/**
 * 溢出检测器 — 计算 token 阈值并判定消息列表是否超限。
 * <p>
 * 检测逻辑：
 *   入口A (PRE_CHECK): threshold = modelTokenLimit × preCheckRatio - autoCompactBuffer
 *   入口B (POST_CHECK): threshold = modelTokenLimit × postCheckRatio - autoCompactBuffer
 *   入口C (PTL_ERROR): 不计算阈值，直接跳到 L5
 * <p>
 * 溢出判定：estimatedTokens >= threshold → 超限，需要压缩
 */
public class OverflowDetector {

    private static final Logger log = LoggerFactory.getLogger(OverflowDetector.class);

    /**
     * 计算 token 阈值。
     *
     * @param modelTokenLimit 模型的 token 上限
     * @param entryPoint      入口类型
     * @param config          压缩配置
     * @return token 阈值（超过此值视为溢出）
     */
    public int calculateThreshold(int modelTokenLimit, EntryPoint entryPoint,
                                  CompactionConfig config) {
        if (config == null) {
            config = new CompactionConfig();
        }
        if (entryPoint == null) {
            entryPoint = EntryPoint.PRE_CHECK;
        }

        CompactionConfig.OverflowConfig overflowConfig = config.getOverflow();
        double ratio;
        if (entryPoint == EntryPoint.PRE_CHECK) {
            ratio = overflowConfig.getPreCheckRatio();
        } else {
            ratio = overflowConfig.getPostCheckRatio();
        }
        int buffer = config.getAutoCompact().getAutoCompactBuffer();
        int threshold = Math.max(0, (int) (modelTokenLimit * ratio) - buffer);

        if (threshold == 0 && modelTokenLimit > 0) {
            // ratio×窗口 ≤ buffer 时阈值钳为 0，任何消息都会判溢出（每轮压缩风暴），
            // 大概率是 ratio/buffer 配置错误（2026-06-12 浏览器实战发现）
            log.warn("[Overflow] 阈值为 0（ratio={} × modelLimit={} ≤ buffer={}），" +
                    "所有消息都将判为溢出，请检查 compaction 配置", ratio, modelTokenLimit, buffer);
        }
        log.info("[Overflow] entryPoint={}, modelLimit={}, ratio={}, buffer={}, threshold={}",
                entryPoint, modelTokenLimit, ratio, buffer, threshold);
        return threshold;
    }

    /**
     * 检查消息列表是否溢出（超限）。
     *
     * @param messages  消息列表
     * @param threshold token 阈值
     * @return true=超限，需要继续压缩；false=不超限，可停止
     */
    public boolean isOverflow(List<ChatMessage> messages, int threshold) {
        int estimatedTokens = L0TokenEstimatorV2.estimateTokensNeutral(messages);
        boolean overflow = estimatedTokens >= threshold;
        log.info("[Overflow] 检查结果: tokens={}, threshold={}, overflow={}", estimatedTokens, threshold, overflow);
        if (overflow) {
            log.info("[Overflow] 超限: tokens={}, threshold={}", estimatedTokens, threshold);
        }
        return overflow;
    }

    /**
     * 估算消息列表的 token 数。
     *
     * @param messages 消息列表
     * @return 估算的 token 数
     */
    public int estimateTokens(List<ChatMessage> messages) {
        return L0TokenEstimatorV2.estimateTokensNeutral(messages);
    }
}