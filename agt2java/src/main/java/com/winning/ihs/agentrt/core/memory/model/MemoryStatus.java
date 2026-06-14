package com.winning.ihs.agentrt.core.memory.model;

public enum MemoryStatus {
    ACTIVE,
    ARCHIVED;

    public static MemoryStatus fromString(String s) {
        if (s == null || s.isBlank()) return ACTIVE;
        try {
            return valueOf(s.toUpperCase());
        } catch (IllegalArgumentException e) {
            return ACTIVE;
        }
    }
}
