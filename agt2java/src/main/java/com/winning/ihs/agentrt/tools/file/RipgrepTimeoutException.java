package com.winning.ihs.agentrt.tools.file;

/**
 * rg 子进程超时 — {@code waitFor(timeout)} 未返回且强制 destroyForcibly 后仍未退出。
 * <p>
 * 进程级隔离保证：主线程不会因为子进程 hang（符号链接环、FUSE、网络盘 stat）而阻塞，
 * 超时后子进程被强制终止，调用方收到本异常并可继续后续工具或返回部分结果。
 */
public class RipgrepTimeoutException extends RuntimeException {

    /** 已收集到的部分结果（可能为空，绝不返回 null） */
    private final java.util.List<String> partialLines;

    public RipgrepTimeoutException(String message, java.util.List<String> partialLines) {
        super(message);
        this.partialLines = partialLines == null ? java.util.List.of() : partialLines;
    }

    public java.util.List<String> getPartialLines() {
        return partialLines;
    }
}
