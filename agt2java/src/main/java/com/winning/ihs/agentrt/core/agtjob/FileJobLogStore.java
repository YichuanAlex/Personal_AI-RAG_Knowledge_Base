package com.winning.ihs.agentrt.core.agtjob;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.Map;


/**
 * 基于文件的 Job 日志存储 — 对应 TS 端 FileJobLogStore。
 *
 * 日志格式：timestamp +durationms service=memory.schedule level key=value... message
 */
public class FileJobLogStore implements JobLogStore {

    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(FileJobLogStore.class);
    /** 日志行的服务前缀标识 */
    private static final String SERVICE_PREFIX = "service=memory.schedule";

    /** 日志文件路径 */
    private final Path filePath;
    /** 是否已关闭 */
    private boolean closed = false;

    /** 构造器，指定日志文件路径并确保目录存在 */
    public FileJobLogStore(String jobLogPath) {
        this.filePath = Paths.get(jobLogPath);
        try {
            Files.createDirectories(filePath.getParent());  // 创建日志文件所在目录
        } catch (IOException ignored) {}  // 目录创建失败时忽略（可能已存在）
    }

    /** 追加一行日志记录 */
    @Override
    public void append(String level, String message, Map<String, Object> extra) {
        if (closed) return;  // 已关闭则不再写入
        // 拼装日志行：时间戳 + 服务前缀 + 级别 + 扩展字段 + 消息
        StringBuilder line = new StringBuilder();
        line.append(Instant.now().toString()).append(" ");  // 当前时间戳
        line.append(SERVICE_PREFIX).append(" ");  // 服务前缀
        line.append(level).append(" ");  // 日志级别
        if (extra != null) {
            // 遍历附加字段，以 key=value 格式拼接
            for (Map.Entry<String, Object> entry : extra.entrySet()) {
                line.append(entry.getKey()).append("=").append(entry.getValue()).append(" ");
            }
        }
        line.append(message).append("\n");  // 日志消息内容
        try {
            // 以追加模式写入日志文件
            Files.writeString(filePath, line.toString(), StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            log.warn("FileJobLogStore append failed: " + e.getMessage());  // 写入失败时记录警告
        }
    }

    /** 关闭日志存储，标记为已关闭 */
    @Override
    public void close() {
        closed = true;  // 设置关闭标志，后续 append 将被跳过
    }
}