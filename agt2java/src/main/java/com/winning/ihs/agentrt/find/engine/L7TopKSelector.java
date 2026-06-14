package com.winning.ihs.agentrt.find.engine;

import java.util.List;

/**
 * L7 TopK 截断 — 管道终点，统一候选结果数量上限。
 * <p>
 * 位于 L6 重排之后，是管道最后一步。
 */
public final class L7TopKSelector {

    private L7TopKSelector() {}

    public static <T> List<T> select(List<T> items, int topK) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        if (topK <= 0 || items.size() <= topK) {
            return items;
        }
        return items.subList(0, topK);
    }
}