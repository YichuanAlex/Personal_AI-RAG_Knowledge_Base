package com.winning.ihs.agentrt.tools.file;

/**
 * rg 二进制不可用 — PATH 上找不到、本地 bin 目录也没有、且下载失败（离线/平台不支持/网络超时）。
 * <p>
 * 工具层捕获后应退化到纯 Java 实现的 fallback 路径，而非直接失败。
 */
public class RipgrepUnavailableException extends RuntimeException {

    public RipgrepUnavailableException(String message) {
        super(message);
    }

    public RipgrepUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
