package com.winning.ihs.agentrt.core.memory.search;

/**
 * Hybrid Search 搜索选项 DTO。
 */
public class HybridSearchOptions {
    private double vectorWeight = 0.7;
    private double textWeight = 0.3;
    private int candidateMultiplier = 3;
    private boolean rerankEnabled = false;

    public HybridSearchOptions() {}

    public double getVectorWeight() { return vectorWeight; }
    public void setVectorWeight(double vectorWeight) { this.vectorWeight = vectorWeight; }
    public double getTextWeight() { return textWeight; }
    public void setTextWeight(double textWeight) { this.textWeight = textWeight; }
    public int getCandidateMultiplier() { return candidateMultiplier; }
    public void setCandidateMultiplier(int candidateMultiplier) { this.candidateMultiplier = candidateMultiplier; }
    public boolean isRerankEnabled() { return rerankEnabled; }
    public void setRerankEnabled(boolean rerankEnabled) { this.rerankEnabled = rerankEnabled; }
}