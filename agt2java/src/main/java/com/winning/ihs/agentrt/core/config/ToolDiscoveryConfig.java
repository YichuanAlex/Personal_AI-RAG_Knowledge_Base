package com.winning.ihs.agentrt.core.config;

/** 统一工具发现（tool_search）配置 */
public class ToolDiscoveryConfig {

    private boolean enabled = true;
    private boolean exposeFamilySearch = false;
    private boolean exposeStatus = false;
    private int defaultTopK = 10;
    private int maxTopK = 30;
    private double restBusinessBoost = 0.15;
    private int rrfK = 60;
    private boolean cacheEnabled = true;
    private long cacheTtlMs = 5 * 60 * 1000L;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public boolean isExposeFamilySearch() { return exposeFamilySearch; }
    public void setExposeFamilySearch(boolean exposeFamilySearch) { this.exposeFamilySearch = exposeFamilySearch; }

    public boolean isExposeStatus() { return exposeStatus; }
    public void setExposeStatus(boolean exposeStatus) { this.exposeStatus = exposeStatus; }

    public int getDefaultTopK() { return defaultTopK; }
    public void setDefaultTopK(int defaultTopK) { this.defaultTopK = defaultTopK; }

    public int getMaxTopK() { return maxTopK; }
    public void setMaxTopK(int maxTopK) { this.maxTopK = maxTopK; }

    public double getRestBusinessBoost() { return restBusinessBoost; }
    public void setRestBusinessBoost(double restBusinessBoost) { this.restBusinessBoost = restBusinessBoost; }

    public int getRrfK() { return rrfK; }
    public void setRrfK(int rrfK) { this.rrfK = rrfK; }

    public boolean isCacheEnabled() { return cacheEnabled; }
    public void setCacheEnabled(boolean cacheEnabled) { this.cacheEnabled = cacheEnabled; }

    public long getCacheTtlMs() { return cacheTtlMs; }
    public void setCacheTtlMs(long cacheTtlMs) { this.cacheTtlMs = cacheTtlMs; }
}
