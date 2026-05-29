package com.winning.ihs.agentrt.core.storage;

import com.winning.ihs.agentrt.base.utils.Identifier;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 工具结果持久化 — 参考 claude-code maybePersistLargeToolResult()。
 *
 * <p>超大工具结果写入磁盘，上下文注入结构化预览（头部 + 尾部 + 文件路径），
 * LLM 可用 Read 工具按需读取完整内容。比简单截断更好——不丢失中间内容。</p>
 *
 * <p>对应 claude-code: src/utils/toolResultStorage.ts</p>
 */
public class ToolResultStorage {

    private static final Logger log = LoggerFactory.getLogger(ToolResultStorage.class);

    /** 持久化阈值（字符数）— 对齐 claude-code DEFAULT_MAX_RESULT_SIZE_CHARS */
    public static final int MAX_PERSIST_CHARS = 50_000;

    /** 预览大小（字符数）— 对齐 claude-code 2000 byte preview */
    public static final int PREVIEW_CHARS = 2000;

    /** 预览头部占比 */
    private static final double HEAD_RATIO = 0.7;

    /** 工具输出目录 — 从 RunDirResolver 动态解析，支持 deployment.rootDir 配置 */
    private static volatile String dir; // 懒初始化

    private static String resolveDir() {
        if (dir != null) return dir;
        try {
            dir = RunDirResolver.resolveToolOutputDir(AgentRTProp.INSTANCE).toString();
        } catch (Exception e) {
            log.warn("Failed to resolve toolOutputDir via RunDirResolver, falling back to default", e);
            dir = ".run/data/tool-output";
        }
        return dir;
    }

    /** 测试或热重载时清空缓存 */
    public static void reset() {
        dir = null;
    }

    /**
     * 持久化结果。
     */
    public static class PersistResult {
        private final String content;     // 注入上下文的预览文本
        private final boolean persisted;  // 是否已持久化到磁盘
        private final String outputPath;  // 完整输出文件路径（未持久化时为 null）
        private final int totalLines;     // 原始结果总行数
        private final int totalChars;     // 原始结果总字符数

        public PersistResult(String content, boolean persisted, String outputPath,
                             int totalLines, int totalChars) {
            this.content = content;
            this.persisted = persisted;
            this.outputPath = outputPath;
            this.totalLines = totalLines;
            this.totalChars = totalChars;
        }

        public String getContent() { return content; }
        public boolean isPersisted() { return persisted; }
        public String getOutputPath() { return outputPath; }
        public int getTotalLines() { return totalLines; }
        public int getTotalChars() { return totalChars; }
    }

    /**
     * 检查工具结果是否超大，如果是则持久化到磁盘并返回预览。
     *
     * <p>未超限时直接返回原始内容（persisted=false）。</p>
     *
     * @param toolName 工具名称（用于日志）
     * @param result   工具返回的原始结果
     * @return 持久化结果（含预览或原始内容）
     */
    public static PersistResult maybePersist(String toolName, String result) {
        if (result == null || result.length() <= MAX_PERSIST_CHARS) {
            return new PersistResult(result, false, null,
                    result != null ? countLines(result) : 0,
                    result != null ? result.length() : 0);
        }

        // 1. 写入完整内容到磁盘
        String outputPath = writeToDisk(result);

        // 2. 生成结构化预览
        String preview = buildPreview(result, outputPath);

        log.warn("Tool {} result persisted: {} chars ({} lines) -> preview {} chars, file: {}",
                toolName, result.length(), countLines(result),
                preview.length(), outputPath);

        return new PersistResult(preview, true, outputPath,
                countLines(result), result.length());
    }

    /**
     * 生成结构化预览：头部 + 省略标记 + 尾部 + 文件信息。
     *
     * <p>确保 LLM 能看到结果的开头（结构/元数据）和结尾（状态/摘要），
     * 并知道如何用 Read 工具读取完整内容。</p>
     */
    private static String buildPreview(String result, String outputPath) {
        int totalLines = countLines(result);
        int totalChars = result.length();

        int headSize = (int) (PREVIEW_CHARS * HEAD_RATIO);
        int tailSize = PREVIEW_CHARS - headSize;

        // 结果太短时不需要预览（理论上不会到这里，因为已经过了阈值检查）
        if (totalChars <= PREVIEW_CHARS * 2) {
            return result;
        }

        String head = result.substring(0, headSize);
        String tail = result.substring(totalChars - tailSize);

        // 尝试在行边界截断，避免截断到半行
        int headEnd = head.lastIndexOf('\n');
        if (headEnd > headSize / 2) {
            head = head.substring(0, headEnd);
        }
        int tailStart = tail.indexOf('\n');
        if (tailStart >= 0 && tailStart < tailSize / 2) {
            tail = tail.substring(tailStart + 1);
        }

        int omittedChars = totalChars - head.length() - tail.length();

        StringBuilder sb = new StringBuilder();
        sb.append(head);
        sb.append("\n\n... [").append(omittedChars).append(" characters omitted] ...\n\n");
        sb.append(tail);
        sb.append("\n\n");

        // 文件信息 + LLM 读取引导
        sb.append("[Result persisted to: ").append(outputPath).append("]");
        sb.append("\n[Total: ").append(totalChars).append(" chars, ")
                .append(totalLines).append(" lines]");
        sb.append("\n[Use Read tool with this path to view full content]");

        return sb.toString();
    }

    private static String writeToDisk(String result) {
        String id = Identifier.ascending("tool");
        String outputPath = resolveDir() + "/" + id;
        try {
            Path outPath = Path.of(outputPath);
            Files.createDirectories(outPath.getParent());
            Files.writeString(outPath, result);
        } catch (IOException e) {
            log.error("Failed to persist tool result: {}", e.getMessage());
            return resolveDir() + "/" + id + " (write failed)";
        }
        return outputPath;
    }

    private static int countLines(String text) {
        if (text == null || text.isEmpty()) return 0;
        int count = 1;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') count++;
        }
        return count;
    }

    /** 获取输出目录 */
    public static String getDir() { return resolveDir(); }

    /** 获取输出目录的 glob 模式（用于 agent allow 列表） */
    public static String getGlob() { return resolveDir() + "/*"; }
}
