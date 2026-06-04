package com.winning.ihs.agentrt.core.patch;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.digitalspace.DigitalSpacePathGuard;
import com.winning.ihs.agentrt.core.patch.PatchHunks.*;
import com.winning.ihs.agentrt.tools.fs.DigitalSpaceFsPathHelper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Patch 应用器 — 将解析后的 hunks 应用到文件系统。
 * 处理文件的新增、删除、更新和移动操作。
 * 从 PatchFacade 提取。
 */
class PatchApplier {

    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(PatchApplier.class);

    /**
     * 解析并应用 Patch 到文件系统 — 对应 TS 端 Patch.applyPatch()。
     */
    static AffectedPaths applyPatch(String patchText) throws IOException {
        ParseResult result = PatchParser.parsePatch(patchText);  // 先解析 Patch 文本
        if (result.getHunks().isEmpty()) {  // 无变更内容时报错
            throw new IllegalArgumentException("No files were modified.");
        }

        // 收集受影响的文件路径
        List<String> added = new ArrayList<>();      // 新增的文件
        List<String> modified = new ArrayList<>();    // 修改的文件
        List<String> deleted = new ArrayList<>();     // 删除的文件

        for (PatchHunk hunk : result.getHunks()) {
            switch (hunk.getType()) {
                case "add": {  // 处理新增文件操作
                    AddHunk addHunk = (AddHunk) hunk;
                    Path filePath = resolveWritablePatchPath(addHunk.getPath());
                    // 确保父目录存在
                    Path parentDir = filePath.getParent();
                    if (parentDir != null && !parentDir.toString().equals(".") && !parentDir.toString().equals("/")) {
                        Files.createDirectories(parentDir);  // 创建必要的目录结构
                    }
                    // 写入新文件内容
                    Files.writeString(filePath, addHunk.getContents(), StandardCharsets.UTF_8);
                    added.add(addHunk.getPath());  // 记录新增路径
                    log.info("Added file: " + addHunk.getPath());
                    break;
                }
                case "delete": {  // 处理删除文件操作
                    DeleteHunk deleteHunk = (DeleteHunk) hunk;
                    Path filePath = resolveWritablePatchPath(deleteHunk.getPath());
                    // 校验文件存在性
                    if (!Files.exists(filePath)) {
                        throw new IOException("Cannot delete non-existent file: " + deleteHunk.getPath());
                    }
                    Files.delete(filePath);  // 删除文件
                    deleted.add(deleteHunk.getPath());  // 记录删除路径
                    log.info("Deleted file: " + deleteHunk.getPath());
                    break;
                }
                case "update": {  // 处理更新文件操作
                    UpdateHunk updateHunk = (UpdateHunk) hunk;
                    Path filePath = resolveWritablePatchPath(updateHunk.getPath());
                    // 校验文件存在性
                    if (!Files.exists(filePath)) {
                        throw new IOException("Cannot update non-existent file: " + updateHunk.getPath());
                    }
                    // 计算更新后的文件内容
                    String newContent = deriveNewContents(filePath, updateHunk.getChunks());

                    if (updateHunk.getMovePath() != null) {  // 需要移动文件
                        Path newPath = resolveWritablePatchPath(updateHunk.getMovePath());
                        // 确保新路径的父目录存在
                        Path newParentDir = newPath.getParent();
                        if (newParentDir != null && !newParentDir.toString().equals(".") && !newParentDir.toString().equals("/")) {
                            Files.createDirectories(newParentDir);  // 创建新路径的目录结构
                        }
                        Files.writeString(newPath, newContent, StandardCharsets.UTF_8);  // 写入新路径
                        Files.delete(filePath);  // 删除旧文件
                        modified.add(updateHunk.getMovePath());  // 记录移动后的路径
                        log.info("Moved file: " + updateHunk.getPath() + " -> " + updateHunk.getMovePath());
                    } else {  // 仅更新内容，不移动文件
                        Files.writeString(filePath, newContent, StandardCharsets.UTF_8);  // 写入更新后的内容
                        modified.add(updateHunk.getPath());  // 记录修改路径
                        log.info("Updated file: " + updateHunk.getPath());
                    }
                    break;
                }
            }
        }

        // 返回受影响的路径集合
        return new AffectedPaths(added, modified, deleted);
    }

    private static Path resolveWritablePatchPath(String path) {
        try {
            return DigitalSpaceFsPathHelper.resolveWritePath(path);
        } catch (DigitalSpacePathGuard.ForbiddenPathException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
    }

    /**
     * 根据更新块推导新文件内容 — 将更新块应用到原始文件行。
     */
    private static String deriveNewContents(Path filePath, List<UpdateChunk> chunks) throws IOException {
        // 读取原始文件内容并按行拆分
        String originalContent = Files.readString(filePath, StandardCharsets.UTF_8);
        List<String> originalLines = new ArrayList<>(Arrays.asList(originalContent.split("\n", -1)));

        // 移除末尾的空行（由 split 产生）
        if (originalLines.size() > 0 && originalLines.get(originalLines.size() - 1).isEmpty()) {
            originalLines.remove(originalLines.size() - 1);
        }

        // 在原始行基础上逐块应用更新
        List<String> resultLines = new ArrayList<>(originalLines);
        int offset = 0;  // 偏移量，追踪已替换的位置

        for (UpdateChunk chunk : chunks) {
            List<String> oldLines = chunk.getOldLines();  // 旧内容行
            List<String> newLines = chunk.getNewLines();  // 新内容行

            // 从偏移位置开始查找旧内容的匹配位置
            int matchStart = PatchParser.findMatch(resultLines, oldLines, offset);
            if (matchStart == -1) {  // 从偏移位置未找到，则从头开始查找
                matchStart = PatchParser.findMatch(resultLines, oldLines, 0);
            }
            if (matchStart == -1) {  // 完全找不到匹配时报错
                throw new IOException("Cannot find matching context for update chunk in " + filePath);
            }

            // 替换匹配的旧行为新行
            resultLines.subList(matchStart, matchStart + oldLines.size()).clear();  // 删除旧行
            resultLines.addAll(matchStart, newLines);  // 插入新行
            offset = matchStart + newLines.size();  // 更新偏移量
        }

        // 确保文件末尾有换行符
        if (resultLines.isEmpty() || !resultLines.get(resultLines.size() - 1).isEmpty()) {
            resultLines.add("");  // 添加空行代表末尾换行
        }

        return String.join("\n", resultLines);  // 用换行符连接为完整文件内容
    }
}