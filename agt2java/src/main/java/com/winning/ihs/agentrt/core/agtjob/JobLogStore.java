package com.winning.ihs.agentrt.core.agtjob;

import java.util.Map;

/**
 * Job 日志存储接口 — 对应 TS 端 base/job/log/JobLogStore.ts。
 *
 * TS JobLogStore：
 * - interface JobLogStore { append(level, message, extra?), close?() }
 * - FileJobLogStore：写入文件，带 "service=memory.schedule" 前缀
 * - NoOpJobLogStore：空操作实现
 *
 * Java 适配：同步 API（TS 为异步），接口 + 两个实现类。
 * 不使用 DI，不使用 Spring 注解。
 */
public interface JobLogStore {

    /**
     * 追加一条日志记录 — 对应 TS 端 JobLogStore.append()。
     *
     * @param level   日志级别（INFO、WARN、ERROR 等）
     * @param message 日志消息
     * @param extra   可选的键值对附加信息（可为 null）
     */
    void append(String level, String message, Map<String, Object> extra);

    /**
     * 关闭存储 — 对应 TS 端 JobLogStore.close?()。
     */
    void close();
}