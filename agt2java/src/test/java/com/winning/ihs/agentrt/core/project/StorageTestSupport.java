package com.winning.ihs.agentrt.core.project;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.shedule.TodoCleanupScheduler;
import com.winning.ihs.agentrt.core.storage.ToolResultStorage;

import java.nio.file.Path;

/** 单元测试 Storage 隔离 — 避免写入模块目录下的 {@code .run/data}。 */
public final class StorageTestSupport {

    private StorageTestSupport() {}

    /**
     * 将 Storage 根目录指向临时目录。
     *
     * @param runRoot 等价于 {@code agentrt.root-dir}（其下派生 {@code data/}）
     * @return close 时恢复全局配置与缓存
     */
    public static AutoCloseable isolate(Path runRoot) {
        String originalRootDir = AgentRTProp.INSTANCE.getRootDir();
        TodoCleanupScheduler originalScheduler = TodoCleanupScheduler.INSTANCE;
        TodoCleanupScheduler testScheduler = null;
        if (TodoCleanupScheduler.INSTANCE == null) {
            testScheduler = new TodoCleanupScheduler();
        }
        Storage.reset();
        ToolResultStorage.reset();
        AgentRTProp.INSTANCE.setRootDir(runRoot.toString());
        TodoCleanupScheduler finalTestScheduler = testScheduler;
        return () -> {
            if (finalTestScheduler != null) {
                finalTestScheduler.cancelAllForTest();
                TodoCleanupScheduler.INSTANCE = originalScheduler;
            }
            Storage.reset();
            ToolResultStorage.reset();
            AgentRTProp.INSTANCE.setRootDir(originalRootDir);
        };
    }
}
