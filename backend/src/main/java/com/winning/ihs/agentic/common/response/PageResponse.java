package com.winning.ihs.agentic.common.response;

import java.util.List;

public record PageResponse<T>(
        List<T> content,
        long totalElements,
        int totalPages,
        int size,
        int number,
        boolean first,
        boolean last,
        boolean empty
) {
    public static <T> PageResponse<T> of(List<T> content, long totalElements, int page, int size) {
        int safeSize = Math.max(size, 1);
        int safePage = Math.max(page, 1);
        int totalPages = (int) Math.ceil((double) totalElements / safeSize);
        return new PageResponse<>(
                content,
                totalElements,
                totalPages,
                safeSize,
                safePage,
                safePage <= 1,
                totalPages <= safePage,
                content.isEmpty()
        );
    }
}
