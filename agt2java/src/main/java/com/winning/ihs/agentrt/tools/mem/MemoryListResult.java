package com.winning.ihs.agentrt.tools.mem;

import com.winning.ihs.agentrt.base.model.Memory;

import java.util.List;

public class MemoryListResult {
    private final List<Memory> items;
    private final long total;

    public MemoryListResult(List<Memory> items, long total) {
        this.items = items;
        this.total = total;
    }

    public List<Memory> getItems() { return items; }
    public long getTotal() { return total; }
}
