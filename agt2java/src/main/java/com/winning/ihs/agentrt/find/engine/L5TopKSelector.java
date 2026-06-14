package com.winning.ihs.agentrt.find.engine;

import java.util.List;

/**
 * L5 TopK 截断 — 管道末段入口，统一候选结果数量上限。
 */
public final class L5TopKSelector {

    private L5TopKSelector() {}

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
