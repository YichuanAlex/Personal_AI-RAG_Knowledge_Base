package com.winning.ihs.agentrt.rag.retrieve;

public record DiversityOptions(
    int maxPerGroup,
    boolean hardCap
) {
    public static final DiversityOptions DEFAULT = new DiversityOptions(2, false);

    public DiversityOptions {
        if (maxPerGroup < 1) throw new IllegalArgumentException("maxPerGroup must be >= 1");
    }
}