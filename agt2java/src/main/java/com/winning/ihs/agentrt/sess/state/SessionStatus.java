package com.winning.ihs.agentrt.sess.state;


/**
 * 会话状态枚举 — 定义会话可处于的生命周期状态。
 * 每个状态包含数值编码、显示标签和图标标识符。
 * 对应 TS 侧的 SessionStatus 定义。
 *
 * <h3>状态语义</h3>
 * <ul>
 *   <li>IDLE(0) — 空闲：会话未在推理，可接受新 prompt（新创建/推理完成/中止）</li>
 *   <li>ACTIVE(1) — 活跃：会话正在推理中，不能发新 prompt</li>
 *   <li>PAUSED(2) — 暂停：用户主动暂停（暂未使用）</li>
 *   <li>COMPLETED(3) — 已完成：对话正常结束（暂未使用）</li>
 *   <li>ERROR(4) — 错误：对话因异常终止（暂未使用）</li>
 *   <li>ARCHIVED(5) — 已归档：会话已存储归档</li>
 * </ul>
 */
public enum SessionStatus {

    IDLE(0, "idle", "⏸"),       // 空闲：等待用户输入
    ACTIVE(1, "active", "▶"),   // 活跃：正在处理请求
    PAUSED(2, "paused", "⏸"),  // 暂停：用户主动暂停（暂未使用）
    COMPLETED(3, "completed", "✓"), // 已完成：对话正常结束（暂未使用）
    ERROR(4, "error", "✗"),     // 错误：对话因异常终止（暂未使用）
    ARCHIVED(5, "archived", "📦"); // 已归档：会话已存储归档

    private final int code;
    private final String label;
    private final String icon;

    SessionStatus(int code, String label, String icon) {
        this.code = code;
        this.label = label;
        this.icon = icon;
    }

    public int getCode() { return code; }
    public String getLabel() { return label; }
    public String getIcon() { return icon; }

    /** 根据数值编码查找对应的 SessionStatus */
    public static SessionStatus fromCode(int code) {
        for (SessionStatus status : values()) {
            if (status.code == code) return status;
        }
        return null;
    }

    /** 根据标签字符串查找对应的 SessionStatus（不区分大小写） */
    public static SessionStatus fromLabel(String label) {
        if (label == null) return null;
        for (SessionStatus status : values()) {
            if (status.label.equalsIgnoreCase(label)) return status;
        }
        return null;
    }
}
