package com.winning.ihs.agentrt.sess.state;


/**
 * 会话状态枚举 — 定义会话可处于的生命周期状态。
 * 每个状态包含数值编码、显示标签和图标标识符。
 * 对应 TS 侧的 SessionStatus 定义。
 */
// 会话状态枚举，定义会话的生命周期状态，每个状态包含数值编码、显示标签和图标标识符
public enum SessionStatus {

    ACTIVE(1, "active", "▶"), // 活跃：正在处理请求
    IDLE(0, "idle", "⏸"), // 空闲：等待用户输入
    PAUSED(2, "paused", "⏸"), // 暂停：用户主动暂停
    COMPLETED(3, "completed", "✓"), // 已完成：对话正常结束
    ERROR(4, "error", "✗"), // 错误：对话因异常终止
    ARCHIVED(5, "archived", "📦"); // 已归档：会话已存储归档

    private final int code; // 状态数值编码
    private final String label; // 状态显示标签
    private final String icon; // 状态图标标识符

    SessionStatus(int code, String label, String icon) {
        this.code = code;
        this.label = label;
        this.icon = icon;
    }

    /**
     * 根据数值编码查找对应的 SessionStatus。
     *
     * @param code 状态数值编码
     * @return 匹配的 SessionStatus，若无匹配则返回 null
     */
    // 根据数值编码查找对应的会话状态
    public static SessionStatus fromCode(int code) {
        for (SessionStatus status : values()) {
            if (status.code == code) {
                return status;
            }
        }
        return null;
    }

    /**
     * 根据标签字符串查找对应的 SessionStatus。
     *
     * @param label 状态标签（不区分大小写）
     * @return 匹配的 SessionStatus，若无匹配则返回 null
     */
    // 根据标签字符串查找对应的会话状态（不区分大小写）
    public static SessionStatus fromLabel(String label) {
        if (label == null) return null;
        for (SessionStatus status : values()) {
            if (status.label.equalsIgnoreCase(label)) {
                return status;
            }
        }
        return null;
    }


}