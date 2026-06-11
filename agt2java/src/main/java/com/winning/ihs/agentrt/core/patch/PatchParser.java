package com.winning.ihs.agentrt.core.patch;

import com.winning.ihs.agentrt.core.patch.PatchHunks.*;

import java.util.ArrayList;
import java.util.List;

/**
 * Patch 解析器 — 解析 Patch 文本为 hunks 结构。
 * 支持 Add File、Delete File、Update File 三种操作类型的解析。
 * 从 PatchFacade 提取。
 */
class PatchParser {

    /**
     * 解析 Patch 文本为 hunks — 对应 TS 端 Patch.parsePatch()。
     */
    static ParseResult parsePatch(String patchText) {
        String cleaned = patchText.trim();  // 清理首尾空白
        String[] lines = cleaned.split("\n");  // 按行拆分文本
        List<PatchHunk> hunks = new ArrayList<>();  // 存储解析出的 hunk 列表

        // 查找 Begin Patch 和 End Patch 标记的位置
        int beginIdx = -1;
        int endIdx = -1;
        for (int i = 0; i < lines.length; i++) {
            String trimmed = lines[i].trim();
            if (trimmed.equals("*** Begin Patch") && beginIdx == -1) beginIdx = i;  // 定位起始标记
            if (trimmed.equals("*** End Patch")) endIdx = i;  // 定位结束标记
        }

        // 校验 Patch 格式有效性
        if (beginIdx == -1 || endIdx == -1 || beginIdx >= endIdx) {
            throw new IllegalArgumentException("Invalid patch format");  // 缺少起始或结束标记时报错
        }

        // 逐行解析 Begin 和 End 之间的内容
        int i = beginIdx + 1;  // 从起始标记下一行开始
        while (i < endIdx) {
            String line = lines[i].trim();

            // 解析 Add File 操作
            if (line.startsWith("*** Add File:")) {
                String filePath = line.substring("*** Add File:".length()).trim();  // 提取文件路径
                StringBuilder content = new StringBuilder();  // 拼接新增文件内容
                i++;
                // 读取以 "+" 开头的行作为新增内容
                while (i < endIdx && !lines[i].trim().startsWith("***")) {
                    String contentLine = lines[i];
                    if (contentLine.startsWith("+")) {  // "+" 前缀行代表新增内容
                        content.append(contentLine.substring(1));
                        // 非最后一行时追加换行符
                        if (i + 1 < endIdx && !lines[i + 1].trim().startsWith("***")) {
                            content.append("\n");
                        }
                    }
                    i++;
                }
                hunks.add(new AddHunk(filePath, content.toString()));
            // 解析 Delete File 操作
            } else if (line.startsWith("*** Delete File:")) {
                String filePath = line.substring("*** Delete File:".length()).trim();  // 提取要删除的文件路径
                hunks.add(new DeleteHunk(filePath));
                i++;
            // 解析 Update File 操作
            } else if (line.startsWith("*** Update File:")) {
                String filePath = line.substring("*** Update File:".length()).trim();  // 提取要更新的文件路径
                i++;
                // 检查是否有移动路径（Move to）
                String movePath = null;
                if (i < endIdx && lines[i].trim().startsWith("*** Move to:")) {
                    movePath = lines[i].trim().substring("*** Move to:".length()).trim();  // 提取移动目标路径
                    i++;
                }
                // 解析 @@ 上下文块中的更新内容
                List<UpdateChunk> chunks = new ArrayList<>();
                while (i < endIdx && !lines[i].trim().startsWith("***")) {
                    if (lines[i].trim().equals("@@")) {  // 遇到 @@ 标记表示一个更新块开始
                        List<String> oldLines = new ArrayList<>();  // 旧内容行
                        List<String> newLines = new ArrayList<>();  // 新内容行
                        i++;
                        // 读取块内的行：- 前缀为旧行，+ 前缀为新行，空格前缀为上下文行
                        while (i < endIdx && !lines[i].trim().equals("@@") && !lines[i].trim().startsWith("***")) {
                            String chunkLine = lines[i];
                            if (chunkLine.startsWith("-")) {  // "-" 前缀行为要删除的旧行
                                oldLines.add(chunkLine.substring(1));
                            } else if (chunkLine.startsWith("+")) {  // "+" 前缀行为要添加的新行
                                newLines.add(chunkLine.substring(1));
                            } else if (chunkLine.startsWith(" ")) {  // 空格前缀行为上下文行（旧行和新行均包含）
                                oldLines.add(chunkLine.substring(1));
                                newLines.add(chunkLine.substring(1));
                            }
                            i++;
                        }
                        chunks.add(new UpdateChunk(oldLines, newLines));
                    } else {
                        i++;
                    }
                }
                hunks.add(new UpdateHunk(filePath, movePath, chunks));
            } else {
                i++;
            }
        }

        return new ParseResult(hunks);
    }

    /**
     * 在文本行中查找旧内容行的连续匹配位置。
     * @param lines 目标行列表
     * @param oldLines 要查找的旧内容行
     * @param startFrom 开始查找的偏移位置
     * @return 匹配起始位置，未找到时返回 -1
     */
    static int findMatch(List<String> lines, List<String> oldLines, int startFrom) {
        if (oldLines.isEmpty()) return startFrom;  // 空内容直接返回起始位置
        // 从 startFrom 开始逐位置尝试匹配
        for (int i = startFrom; i <= lines.size() - oldLines.size(); i++) {
            boolean match = true;
            for (int j = 0; j < oldLines.size(); j++) {  // 逐行对比是否完全匹配
                if (!lines.get(i + j).equals(oldLines.get(j))) {
                    match = false;
                    break;
                }
            }
            if (match) return i;
        }
        return -1;
    }
}