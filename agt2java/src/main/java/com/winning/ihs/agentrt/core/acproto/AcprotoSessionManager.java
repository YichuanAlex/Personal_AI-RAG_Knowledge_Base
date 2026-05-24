package com.winning.ihs.agentrt.core.acproto;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;



import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

/**
 * Session mode manager for ACP — mirrors TS agent/acproto/AcprotoSessionManager.ts.
 * Tracks the interaction mode (editor/terminal/sidebar/headless) for each ACP session.
 */
public class AcprotoSessionManager {

    public AcprotoSessionManager() { INSTANCE = this; } // 构造时设置全局单例
    public static volatile AcprotoSessionManager INSTANCE; // 全局单例实例
    private static final Logger log = LoggerFactory.getLogger(AcprotoSessionManager.class); // 日志记录器

    private final ConcurrentHashMap<String, AcprotoSessionMode> sessionModes = new ConcurrentHashMap<>(); // 会话ID→交互模式映射

    /** 注册会话及其交互模式
     * @param sessionId 会话ID
     * @param mode 会话交互模式 */
    public void register(String sessionId, AcprotoSessionMode mode) {
        sessionModes.put(sessionId, mode);
        log.info("Registered session {} with mode {}", sessionId, mode);
    }

    /** 获取指定会话的交互模式
     * @param sessionId 会话ID
     * @return 会话交互模式，未注册时返回 null */
    public AcprotoSessionMode getMode(String sessionId) {
        return sessionModes.get(sessionId);
    }

    /** 从模式跟踪中移除会话
     * @param sessionId 要移除的会话ID */
    public void remove(String sessionId) {
        AcprotoSessionMode removed = sessionModes.remove(sessionId);
        if (removed != null) {
            log.info("Removed session mode for {}", sessionId);
        }
    }

    public ConcurrentHashMap<String, AcprotoSessionMode> getSessionModes() { return sessionModes; }
}