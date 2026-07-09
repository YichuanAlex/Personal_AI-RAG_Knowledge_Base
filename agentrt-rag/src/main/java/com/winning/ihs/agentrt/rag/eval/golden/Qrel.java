package com.winning.ihs.agentrt.rag.eval.golden;

import java.util.List;

public record Qrel(
    String evidenceId,
    Grade grade
) {
    public enum Grade {
        IRRELEVANT(0),
        RELATED_BUT_INSUFFICIENT(1),
        SUPPORTING(2),
        DIRECT_GOLD_EVIDENCE(3);

        private final int value;

        Grade(int value) {
            this.value = value;
        }

        public int value() { return value; }

        public static Grade fromValue(int v) {
            for (Grade g : values()) {
                if (g.value == v) return g;
            }
            throw new IllegalArgumentException("Unknown grade value: " + v);
        }
    }
}