package com.winning.ihs.agentrt.sess.state;

/**
    * 线程本地会话上下文 — 提供线程级别的会话标识存储
    * 使工具和处理器无需显式传参即可获取当前会话标识
    * 在提示请求开始时设置，完成后清除
 */
// 线程本地会话上下文，允许工具和处理器通过线程本地变量获取当前会话标识，无需显式传参
public class SessionContext {

    // 线程本地变量，存储当前线程关联的会话标识
    private static final ThreadLocal<String> CURRENT_SESSION = new ThreadLocal<>();

    /** 设置当前线程的会话标识 */
    // 设置当前线程关联的会话标识
    public static void setCurrent(String sessionId) {
        CURRENT_SESSION.set(sessionId);
    }

    /** 获取当前线程的会话标识 */
    // 获取当前线程关联的会话标识
    public static String getCurrent() {
        return CURRENT_SESSION.get();
    }

    /** 清除当前线程的会话标识 */
    // 清除当前线程关联的会话标识
    public static void clear() {
        CURRENT_SESSION.remove();
    }
}
