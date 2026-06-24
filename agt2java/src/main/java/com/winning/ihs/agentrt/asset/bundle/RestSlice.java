package com.winning.ihs.agentrt.asset.bundle;

import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestPartition;

import java.util.List;

/** REST 分区切片 — 分区元数据 + catalog 内全部 operation。 */
public final class RestSlice {

    private final RestPartition partition;
    private final List<RestOperation> operations;

    public RestSlice(RestPartition partition, List<RestOperation> operations) {
        this.partition = partition;
        this.operations = List.copyOf(operations);
    }

    public RestPartition partition() { return partition; }

    public List<RestOperation> operations() { return operations; }
}
