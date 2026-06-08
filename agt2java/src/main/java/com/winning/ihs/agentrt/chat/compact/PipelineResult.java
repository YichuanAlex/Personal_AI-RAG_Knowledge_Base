package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.msg.core.ChatMessage;

import java.util.List;

/**
    * 管道执行结果 — 五层压缩管道编排后的输出封装
    * <p>
    * 包含：
    * - resultMessages: 压缩后的消息列表
    * - layerReached: 到达的最高层数(1-5)
    * - totalTokensSaved: 总共节省的 token 数
    * - needsRecovery: 是否需要恢复
    * - recoveryResult: 恢复管道结果（L4完成后才有）
    * - qualityResult: 质量校验结果（L4完成后才有）
    * - isFatal: 是否需要终止/reset
 */
public class PipelineResult {

    /** 压缩后的消息列表 */
    private final List<ChatMessage> resultMessages;

    /** 到达的最高层数(1-5) */
    private final int layerReached;

    /** 入口类型 */
    private final EntryPoint entryPoint;

    /** 总共节省的 token 数 */
    private final int totalTokensSaved;

    /** 是否需要恢复 */
    private final boolean needsRecovery;

    /** 恢复管道结果（L4完成后才有） */
    private final RecoveryResult recoveryResult;

    /** 质量校验结果（L4完成后才有） */
    private final QualityCheckResult qualityResult;

    /** 是否需要终止/reset（FATAL） */
    private final boolean isFatal;

    /**
        * 构造管道执行结果
        * @param resultMessages    压缩后的消息列表
        * @param layerReached      到达的最高层数(1-5)
        * @param entryPoint        入口类型
        * @param totalTokensSaved  总共节省的 token 数
        * @param needsRecovery     是否需要恢复
        * @param recoveryResult    恢复管道结果
        * @param qualityResult     质量校验结果
        * @param isFatal           是否需要终止
     */
    public PipelineResult(List<ChatMessage> resultMessages, int layerReached,
                          EntryPoint entryPoint, int totalTokensSaved,
                          boolean needsRecovery, RecoveryResult recoveryResult,
                          QualityCheckResult qualityResult, boolean isFatal) {
        this.resultMessages = resultMessages;
        this.layerReached = layerReached;
        this.entryPoint = entryPoint;
        this.totalTokensSaved = totalTokensSaved;
        this.needsRecovery = needsRecovery;
        this.recoveryResult = recoveryResult;
        this.qualityResult = qualityResult;
        this.isFatal = isFatal;
    }

    // ===== getters =====

    public List<ChatMessage> getResultMessages() {
        return resultMessages;
    }

    /** 向后兼容: getMessages() 等同于 getResultMessages() */
    public List<ChatMessage> getMessages() {
        return resultMessages;
    }

    public int getLayerReached() {
        return layerReached;
    }

    public EntryPoint getEntryPoint() {
        return entryPoint;
    }

    public int getTotalTokensSaved() {
        return totalTokensSaved;
    }

    public boolean needsRecovery() {
        return needsRecovery;
    }

    public RecoveryResult getRecoveryResult() {
        return recoveryResult;
    }

    public QualityCheckResult getQualityResult() {
        return qualityResult;
    }

    public boolean isFatal() {
        return isFatal;
    }
}