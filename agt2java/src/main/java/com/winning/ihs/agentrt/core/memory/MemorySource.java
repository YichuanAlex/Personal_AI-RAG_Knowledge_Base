package com.winning.ihs.agentrt.core.memory;

/**
    * 记忆写入来源 — 决定初始置信度
    * ACTIVE: LLM主动调用 → conf初始0.9, 衰减λ打折
    * FLUSH: 上下文压缩联动 → conf初始0.85(半主动)
    * PASSIVE: 后台提取/DailyJob → conf初始0.7, 衰减λ不打折
 */
public enum MemorySource {
    ACTIVE(0.9, true, "主动写入"),
    FLUSH(0.85, true, "压缩联动"),
    PASSIVE(0.7, false, "被动提取");

    private final double initConfidence;
    private final boolean lambdaDiscount; // 主动λ额外打折
    private final String zh;

    MemorySource(double initConfidence, boolean lambdaDiscount, String zh) {
        this.initConfidence = initConfidence;
        this.lambdaDiscount = lambdaDiscount;
        this.zh = zh;
    }

    public double getInitConfidence() { return initConfidence; }
    public boolean isLambdaDiscount() { return lambdaDiscount; }
    public String getZh() { return zh; }

    /** 从字符串解析来源 — 用于从DB VARCHAR读取时还原为enum */
    public static MemorySource fromString(String name) {
        if (name == null || name.isEmpty()) return null;
        for (MemorySource s : values()) {
            if (s.name().equalsIgnoreCase(name)) return s;
        }
        return null;
    }
}