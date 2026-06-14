package com.winning.ihs.agentrt.core.memory;

import java.util.Set;

/**
 * 记忆类型枚举 — 6 类平级
 * 长期：IDENTITY, PREFERENCE, PRACTICE, PROJECT_PORTRAIT
 * 短期：PROJECT_JOURNAL, PROJECT_LESSON
 */
public enum MemoryType {
    IDENTITY(true),
    PREFERENCE(true),
    PRACTICE(true),
    PROJECT_PORTRAIT(true),
    PROJECT_JOURNAL(false),
    PROJECT_LESSON(false);

    private final boolean longTerm;

    MemoryType(boolean longTerm) {
        this.longTerm = longTerm;
    }

    public boolean isLongTerm() { return longTerm; }
    public boolean isShortTerm() { return !longTerm; }

    /** 用户层类型（workspace_scope 始终为空） */
    public boolean isUserLevel() {
        return this == IDENTITY || this == PREFERENCE || this == PRACTICE;
    }

    /** 工作空间层类型 */
    public boolean isWorkspaceLevel() {
        return !isUserLevel();
    }

    /** 衰减系数 λ（每天） */
    public double decayLambda() {
        return longTerm ? 0.001 : 0.01;
    }

    private static final Set<MemoryType> USER_LEVEL_TYPES = Set.of(IDENTITY, PREFERENCE, PRACTICE);

    public static MemoryType fromString(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return valueOf(s.toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
