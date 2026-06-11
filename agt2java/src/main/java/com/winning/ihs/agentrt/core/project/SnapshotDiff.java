package com.winning.ihs.agentrt.core.project;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 快照差异计算 — 对应 TS 端 project/SnapshotDiff.ts。
 *
 * TS SnapshotDiff 计算两个快照之间的差异：
 * - 文件新增、修改、删除
 *
 * Java 适配：结构化一对一对齐。
 */
public class SnapshotDiff {

    private List<String> added = List.of();      // 新增的文件列表
    private List<String> modified = List.of();   // 修改的文件列表
    private List<String> deleted = List.of();    // 删除的文件列表

    /**
     * 计算前后文件集的差异 — 对应 TS 端 SnapshotDiff。
     */
    public static SnapshotDiff compute(List<String> before, List<String> after) {
        SnapshotDiff diff = new SnapshotDiff();
        Set<String> beforeSet = new HashSet<>(before);  // 前文件集转为 HashSet
        Set<String> afterSet = new HashSet<>(after);    // 后文件集转为 HashSet

        // 在 after 中但不在 before 中的文件为新增
        diff.setAdded(after.stream().filter(f -> !beforeSet.contains(f)).toList());
        // 在 before 中但不在 after 中的文件为删除
        diff.setDeleted(before.stream().filter(f -> !afterSet.contains(f)).toList());
        // 同时存在于 before 和 after 中的文件为修改
        diff.setModified(after.stream().filter(beforeSet::contains).toList());

        return diff;
    }

    /** 默认无参构造器 */
    public SnapshotDiff() { }

    /** 全属性构造器 */
    public SnapshotDiff(List<String> added, List<String> modified, List<String> deleted) {
        this.added = added;
        this.modified = modified;
        this.deleted = deleted;
    }

    public List<String> getAdded() { return added; }
    public void setAdded(List<String> added) { this.added = added; }
    public List<String> getModified() { return modified; }
    public void setModified(List<String> modified) { this.modified = modified; }
    public List<String> getDeleted() { return deleted; }
    public void setDeleted(List<String> deleted) { this.deleted = deleted; }
}