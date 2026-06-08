package com.winning.ihs.agentrt.core.memory;

/**
    * 租户配额管理器 — Phase 8-2
    * 每租户最大条目+容量限制；超配额拒绝+告警
    * 90%配额时发出warning(接近上限)
 */
public class MemoryQuotaManager {

    private static final double WARNING_THRESHOLD = 0.9; // 90%触发告警

    /** 检查配额是否允许写入 */
    public static QuotaResult checkQuota(String tenantId, int currentEntries, int currentCapacityKb,
                                          QuotaConfig config) {
        if (config == null) config = new QuotaConfig();

        boolean overEntries = currentEntries >= config.getMaxEntries();
        boolean overCapacity = currentCapacityKb >= config.getMaxCapacityKb();

        StringBuilder reason = new StringBuilder();
        if (overEntries) reason.append("entries quota exceeded: ").append(currentEntries).append("/").append(config.getMaxEntries()).append("; ");
        if (overCapacity) reason.append("capacity quota exceeded: ").append(currentCapacityKb).append("KB/").append(config.getMaxCapacityKb()).append("KB");

        boolean isAllowed = !overEntries && !overCapacity;

        // 检查是否接近上限(warning)
        boolean warning = false;
        String warningMsg = null;
        double entriesRatio = (double) currentEntries / config.getMaxEntries();
        double capacityRatio = (double) currentCapacityKb / config.getMaxCapacityKb();
        if (isAllowed && (entriesRatio >= WARNING_THRESHOLD || capacityRatio >= WARNING_THRESHOLD)) {
            warning = true;
            warningMsg = "approaching quota limit";
        }

        return new QuotaResult(isAllowed, !isAllowed, reason.toString().isEmpty() ? null : reason.toString(),
            warning, warningMsg);
    }

    // ── Inner Classes ──

    /** 配额配置 */
    public static class QuotaConfig {
        private int maxEntries = 1000;
        private int maxCapacityKb = 10240; // 10MB

        public int getMaxEntries() { return maxEntries; }
        public void setMaxEntries(int maxEntries) { this.maxEntries = maxEntries; }
        public int getMaxCapacityKb() { return maxCapacityKb; }
        public void setMaxCapacityKb(int maxCapacityKb) { this.maxCapacityKb = maxCapacityKb; }
    }

    /** 配额检查结果 */
    public static class QuotaResult {
        private final boolean allowed;
        private final boolean overQuota;
        private final String reason;
        private final boolean warning;
        private final String warningMessage;

        public QuotaResult(boolean allowed, boolean overQuota, String reason,
                           boolean warning, String warningMessage) {
            this.allowed = allowed;
            this.overQuota = overQuota;
            this.reason = reason;
            this.warning = warning;
            this.warningMessage = warningMessage;
        }

        public boolean isAllowed() { return allowed; }
        public boolean isOverQuota() { return overQuota; }
        public String getReason() { return reason; }
        public boolean isWarning() { return warning; }
        public String getWarning() { return warningMessage; }
    }
}