package com.winning.ihs.agentrt.sess.content;

/**
 * Summary statistics — mirrors TS Session.Info.summary.
 */
// 摘要统计数据，对应 TS 侧的 Session.Info.summary，记录增删行数和文件数
public class SummaryStats {
    private int additions; // 新增行数
    private int deletions; // 删除行数
    private int files; // 变更文件数

    public SummaryStats() { }

    public SummaryStats(int additions, int deletions, int files) {
        this.additions = additions;
        this.deletions = deletions;
        this.files = files;
    }

    public int getAdditions() { return this.additions; }
    public void setAdditions(int additions) { this.additions = additions; }
    public int getDeletions() { return this.deletions; }
    public void setDeletions(int deletions) { this.deletions = deletions; }
    public int getFiles() { return this.files; }
    public void setFiles(int files) { this.files = files; }

    // 构建器模式入口
    public static SummaryStatsBuilder builder() { return new SummaryStatsBuilder(); }

    // 摘要统计构建器内部类
    public static class SummaryStatsBuilder {
        private int additions;
        private int deletions;
        private int files;

        public SummaryStatsBuilder additions(int additions) { this.additions = additions; return this; }
        public SummaryStatsBuilder deletions(int deletions) { this.deletions = deletions; return this; }
        public SummaryStatsBuilder files(int files) { this.files = files; return this; }
        public SummaryStats build() { return new SummaryStats(additions, deletions, files); }
    }
}