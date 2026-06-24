package com.winning.ihs.agentrt.base.api;

/**
 * JobApi 全局静态持有者 — 由 JobApiImpl 或 DiskJobApiImpl 在构造器中赋值。
 *
 * <p>宿主和 Controller 通过 {@link JobApiHolder#INSTANCE} 访问当前活跃的 JobApi 实现，
 * 无需关心底层是 DB 还是 Disk 模式。</p>
 */
public class JobApiHolder {
    public static volatile JobApi INSTANCE;
}
