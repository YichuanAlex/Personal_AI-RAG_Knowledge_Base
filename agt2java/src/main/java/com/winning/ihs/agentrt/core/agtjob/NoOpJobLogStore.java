package com.winning.ihs.agentrt.core.agtjob;

import java.util.Map;

/**
 * 空操作的 Job 日志存储 — 对应 TS 端 NoOpJobLogStore。
 * append/close 方法均不做任何操作。
 */
public class NoOpJobLogStore implements JobLogStore {

    /** 空操作 — 不写入任何日志 */
    @Override
    public void append(String level, String message, Map<String, Object> extra) {
        // no-op — 无操作
    }

    /** 空操作 — 不执行任何关闭逻辑 */
    @Override
    public void close() {
        // no-op — 无操作
    }
}