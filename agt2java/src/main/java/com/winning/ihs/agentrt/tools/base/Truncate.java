package com.winning.ihs.agentrt.tools.base;

import com.winning.ihs.agentrt.base.utils.Identifier;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** 输出截断工具 — 对应 TS Truncate，处理超长工具输出的截断和文件写入 */
public class Truncate {

    private static final String DIR = ".run/data/tool-output"; // 截断内容输出目录
    public static final String GLOB = DIR + "/*"; // 截断文件的 glob 模式
    public static final int MAX_LINES = 2000; // 最大保留行数
    public static final int MAX_BYTES = 50 * 1024; // 最大保留字节数（50KB）

    /** 截断方向枚举 — HEAD 保留头部，TAIL 保留尾部 */
    public enum Direction {
        HEAD,
        TAIL
    }

    /** 截断选项 — 配置最大行数、最大字节数和截断方向 */
    public static class Options {
        private int maxLines = MAX_LINES; // 最大保留行数
        private int maxBytes = MAX_BYTES; // 最大保留字节数
        private Direction direction = Direction.HEAD; // 截断方向

        public Options() {}

        public Options(int maxLines, int maxBytes, Direction direction) {
            this.maxLines = maxLines;
            this.maxBytes = maxBytes;
            this.direction = direction;
        }

        public int getMaxLines() { return maxLines; }
        public void setMaxLines(int maxLines) { this.maxLines = maxLines; }
        public int getMaxBytes() { return maxBytes; }
        public void setMaxBytes(int maxBytes) { this.maxBytes = maxBytes; }
        public Direction getDirection() { return direction; }
        public void setDirection(Direction direction) { this.direction = direction; }

        public static OptionsBuilder builder() { return new OptionsBuilder(); }
    }

    public static class OptionsBuilder {
        private int maxLines = MAX_LINES;
        private int maxBytes = MAX_BYTES;
        private Direction direction = Direction.HEAD;

        public OptionsBuilder maxLines(int maxLines) { this.maxLines = maxLines; return this; }
        public OptionsBuilder maxBytes(int maxBytes) { this.maxBytes = maxBytes; return this; }
        public OptionsBuilder direction(Direction direction) { this.direction = direction; return this; }
        public Options build() { return new Options(maxLines, maxBytes, direction); }
    }

    /** 截断结果 — 包含预览内容、是否截断标记和完整输出路径 */
    public static class Result {
        private String content; // 预览内容
        private boolean truncated; // 是否被截断
        private String outputPath; // 完整输出文件路径

        public Result() {}

        public Result(String content, boolean truncated, String outputPath) {
            this.content = content;
            this.truncated = truncated;
            this.outputPath = outputPath;
        }

        public String getContent() { return content; }
        public void setContent(String content) { this.content = content; }
        public boolean isTruncated() { return truncated; }
        public void setTruncated(boolean truncated) { this.truncated = truncated; }
        public String getOutputPath() { return outputPath; }
        public void setOutputPath(String outputPath) { this.outputPath = outputPath; }

        public static ResultBuilder builder() { return new ResultBuilder(); }
    }

    public static class ResultBuilder {
        private String content;
        private boolean truncated;
        private String outputPath;

        public ResultBuilder content(String content) { this.content = content; return this; }
        public ResultBuilder truncated(boolean truncated) { this.truncated = truncated; return this; }
        public ResultBuilder outputPath(String outputPath) { this.outputPath = outputPath; return this; }
        public Result build() { return new Result(content, truncated, outputPath); }
    }

    public static Result output(String text) {
        return output(text, Options.builder().build());
    }

    public static Result output(String text, Options options) {
        if (text == null || text.isEmpty()) {
            return Result.builder().content(text != null ? text : "").truncated(false).build();
        }

        String[] lines = text.split("\n");
        if (lines.length <= options.getMaxLines() && text.length() <= options.getMaxBytes()) {
            return Result.builder().content(text).truncated(false).build();
        }

        StringBuilder preview = new StringBuilder();
        int keptLines = 0;
        int keptBytes = 0;
        int startLine = options.getDirection() == Direction.TAIL
                ? Math.max(0, lines.length - options.getMaxLines())
                : 0;
        int endLine = options.getDirection() == Direction.TAIL
                ? lines.length
                : Math.min(lines.length, options.getMaxLines());

        for (int i = startLine; i < endLine; i++) {
            String line = lines[i];
            if (keptBytes + line.length() + 1 > options.getMaxBytes()) break;
            preview.append(line).append("\n");
            keptLines++;
            keptBytes += line.length() + 1;
        }

        String toolId = Identifier.ascending("tool");
        String outputPath = DIR + "/" + toolId;
        try {
            Path outPath = Path.of(outputPath);
            Files.createDirectories(outPath.getParent());
            Files.writeString(outPath, text);
        } catch (IOException e) {
            outputPath = null;
        }

        String notice = "\n[Output truncated: " + lines.length + " lines total, showing "
                + keptLines + " " + options.getDirection().name().toLowerCase() + " lines]";
        if (outputPath != null) {
            notice += "\n[Full output written to: " + outputPath + "]";
        }

        return Result.builder()
                .content(preview.toString() + notice)
                .truncated(true)
                .outputPath(outputPath)
                .build();
    }

    public static void cleanup() {
        try {
            Path dir = Path.of(DIR);
            if (!Files.exists(dir)) return;

            long cutoff = System.currentTimeMillis() - 7 * 24 * 60 * 60 * 1000L;
            Files.list(dir)
                    .filter(f -> f.getFileName().toString().startsWith("tool_"))
                    .filter(f -> {
                        try {
                            return Files.getLastModifiedTime(f).toMillis() < cutoff;
                        } catch (IOException e) { return false; }
                    })
                    .forEach(f -> {
                        try { Files.delete(f); } catch (IOException e) { /* ignore */ }
                    });
        } catch (IOException e) {
            // Ignore cleanup errors
        }
    }

    public static final String getDIR() { return DIR; }
}