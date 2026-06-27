package com.winning.ihs.agentrt.tools.mem;

import com.winning.ihs.agentrt.core.memory.MemoryStatus;
import com.winning.ihs.agentrt.core.memory.MemoryType;

/** 记忆管理 UI 列表查询参数 */
public class MemoryListQuery {

    public enum DurationFilter {
        ALL, LONG, SHORT
    }

    public enum MountFilter {
        ALL, GLOBAL, WORKSPACE
    }

    private String keyword;
    private MemoryType type;
    private DurationFilter duration = DurationFilter.ALL;
    private MountFilter mount = MountFilter.ALL;
    private MemoryStatus status = MemoryStatus.ACTIVE;
    private int page = 1;
    private int size = 50;

    public String getKeyword() { return keyword; }
    public void setKeyword(String keyword) { this.keyword = keyword; }
    public MemoryType getType() { return type; }
    public void setType(MemoryType type) { this.type = type; }
    public DurationFilter getDuration() { return duration; }
    public void setDuration(DurationFilter duration) { this.duration = duration != null ? duration : DurationFilter.ALL; }
    public MountFilter getMount() { return mount; }
    public void setMount(MountFilter mount) { this.mount = mount != null ? mount : MountFilter.ALL; }
    public MemoryStatus getStatus() { return status; }
    public void setStatus(MemoryStatus status) { this.status = status != null ? status : MemoryStatus.ACTIVE; }
    public int getPage() { return page; }
    public void setPage(int page) { this.page = Math.max(page, 1); }
    public int getSize() { return size; }
    public void setSize(int size) { this.size = size > 0 ? size : 50; }
}
