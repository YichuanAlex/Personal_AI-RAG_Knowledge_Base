package com.winning.ihs.agentrt.core.patch;

import java.util.List;

/**
    * Patch 数据类 — 包含所有 Hunk 类型和结果类定义
    * 从 PatchFacade 提取出的独立数据结构
 */
public class PatchHunks {

    private PatchHunks() {} // 工具类，禁止实例化

    /** Patch Hunk 基础接口 */
    public interface PatchHunk {
        String getType();   // 获取 Hunk 类型（add/delete/update）
        String getPath();   // 获取文件路径
    }

    /** 新增文件 Hunk — 包含文件路径和内容 */
    public static class AddHunk implements PatchHunk {
        private final String path;           // 新增文件路径
        private final String contents;       // 新增文件内容
        public AddHunk(String path, String contents) { this.path = path; this.contents = contents; }
        @Override public String getType() { return "add"; }
        @Override public String getPath() { return path; }
        public String getContents() { return contents; }
    }

    /** 删除文件 Hunk — 仅包含文件路径 */
    public static class DeleteHunk implements PatchHunk {
        private final String path;           // 要删除的文件路径
        public DeleteHunk(String path) { this.path = path; }
        @Override public String getType() { return "delete"; }
        @Override public String getPath() { return path; }
    }

    /** 更新文件 Hunk — 包含文件路径、可选移动路径和更新块列表 */
    public static class UpdateHunk implements PatchHunk {
        private final String path;           // 原文件路径
        private final String movePath;       // 移动目标路径（可为 null）
        private final List<UpdateChunk> chunks;  // 更新块列表
        public UpdateHunk(String path, String movePath, List<UpdateChunk> chunks) {
            this.path = path; this.movePath = movePath; this.chunks = chunks;
        }
        @Override public String getType() { return "update"; }
        @Override public String getPath() { return path; }
        public String getMovePath() { return movePath; }
        public List<UpdateChunk> getChunks() { return chunks; }
    }

    /** 单个 @@ 上下文块，包含行级别的变更 */
    public static class UpdateChunk {
        private final List<String> oldLines;  // 旧文件行内容
        private final List<String> newLines;  // 新文件行内容
        public UpdateChunk(List<String> oldLines, List<String> newLines) {
            this.oldLines = oldLines; this.newLines = newLines;
        }
        public List<String> getOldLines() { return oldLines; }
        public List<String> getNewLines() { return newLines; }
    }

    /** parsePatch 的解析结果 */
    public static class ParseResult {
        private final List<PatchHunk> hunks;  // 解析出的 Hunk 列表
        public ParseResult(List<PatchHunk> hunks) { this.hunks = hunks; }
        public List<PatchHunk> getHunks() { return hunks; }
    }

    /** applyPatch 的应用结果 — 记录受影响的文件路径 */
    public static class AffectedPaths {
        private final List<String> added;      // 新增的文件路径列表
        private final List<String> modified;   // 修改的文件路径列表
        private final List<String> deleted;    // 删除的文件路径列表
        public AffectedPaths(List<String> added, List<String> modified, List<String> deleted) {
            this.added = added; this.modified = modified; this.deleted = deleted;
        }
        public List<String> getAdded() { return added; }
        public List<String> getModified() { return modified; }
        public List<String> getDeleted() { return deleted; }
    }
}