package com.winning.ihs.agentrt.core.project;

import jakarta.servlet.http.HttpServletRequest;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.function.Supplier;

/**
 * 请求级智能体工作目录 — 对齐 TS 端 Server.resolveRequestContext + Instance.provide。
 * 前端 ?directory= / X-Agentrt-Directory 表示智能体工作区（如 mdt-agt），
 * 与 JVM 启动目录（agt2java）无关。
 */
public final class InstanceContext {

    /** ThreadLocal 存储当前请求绑定的工作目录 */
    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private InstanceContext() {}

  /** 当前请求绑定的工作目录；未绑定时返回 null */
    public static String get() {
        return CURRENT.get();  // 从 ThreadLocal 获取当前绑定的目录
    }

    /** 设置当前请求的工作目录；空值时清除绑定 */
    public static void set(String directory) {
        if (directory == null || directory.isBlank()) {
            CURRENT.remove();  // 空值时移除 ThreadLocal 绑定
        } else {
            CURRENT.set(directory.trim());  // 设置并去除空白
        }
    }

    /** 清除当前请求的工作目录绑定 */
    public static void clear() {
        CURRENT.remove();  // 清除 ThreadLocal
    }

    /**
     * 解析 HTTP 请求中的工作目录：优先 query 参数 directory > header X-Agentrt-Directory。
     * 与 TS 一致，不在此处回退 user.dir（由 Instance.directory() 统一回退）。
     */
    public static String resolveFromRequest(HttpServletRequest request) {
        if (request == null) {  // 请求为空时返回 null
            return null;
        }
        // 优先从 query 参数获取 directory
        String raw = request.getParameter("directory");
        if (raw == null || raw.isBlank()) {
            // 其次从 header X-Agentrt-Directory 获取
            raw = request.getHeader("X-Agentrt-Directory");
        }
        if (raw == null || raw.isBlank()) {  // 两者均为空时返回 null
            return null;
        }
        try {
            // URL 解码工作目录路径
            return URLDecoder.decode(raw.trim(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return raw.trim();  // 解码失败时直接返回 trim 后的原始值
        }
    }

    /** 在指定目录上下文中执行 Runnable，完成后恢复原上下文 */
    public static void run(String directory, Runnable action) {
        String prev = get();  // 保存之前的上下文
        set(directory);       // 设置新的工作目录
        try {
            action.run();     // 执行操作
        } finally {
            // 恢复之前的上下文
            if (prev == null || prev.isBlank()) {
                clear();      // 之前为空则清除
            } else {
                set(prev);    // 否则恢复之前的值
            }
        }
    }

    /** 在指定目录上下文中执行 Supplier，完成后恢复原上下文并返回结果 */
    public static <T> T call(String directory, Supplier<T> action) {
        String prev = get();  // 保存之前的上下文
        set(directory);       // 设置新的工作目录
        try {
            return action.get();  // 执行操作并返回结果
        } finally {
            // 恢复之前的上下文
            if (prev == null || prev.isBlank()) {
                clear();      // 之前为空则清除
            } else {
                set(prev);    // 否则恢复之前的值
            }
        }
    }
}
