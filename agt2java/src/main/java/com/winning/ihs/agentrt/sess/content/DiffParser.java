package com.winning.ihs.agentrt.sess.content;

import com.winning.ihs.agentrt.sess.flow.SessionDiffEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Git diff output parser — mirrors TS SessionSummary.parseDiffOutput.
 */
// Git 差异输出解析器，对应 TS 侧的 SessionSummary.parseDiffOutput，将 git diff 输出转换为 FileDiff 列表
public class DiffParser {

    private DiffParser() { /* utility class */ }

    /**
     * Parse git diff output into FileDiff list.
     */
    // 解析 git diff 输出文本，提取每个文件的增删行数
    public static List<SessionDiffEvent.FileDiff> parseDiffOutput(String diffText) {
        List<SessionDiffEvent.FileDiff> result = new ArrayList<>();
        if (diffText == null || diffText.isEmpty()) return result;

        String[] lines = diffText.split("\n");
        // 逐行解析：提取 diff --git 行中的文件名，统计增删行
        String currentFile = null; // 当前解析到的文件路径
        for (String line : lines) {
            if (line.startsWith("diff --git")) {
                String[] parts = line.split("\\s+");
                if (parts.length >= 3) {
                    currentFile = parts[2].substring(2);
                }
            } else if (line.startsWith("---") || line.startsWith("+++")) {
                continue;
            } else if (currentFile != null && (line.startsWith("+") || line.startsWith("-"))) {
                result.add(SessionDiffEvent.FileDiff.builder()
                        .file(currentFile)
                        .additions(line.startsWith("+") ? 1 : 0)
                        .deletions(line.startsWith("-") ? 1 : 0)
                        .status("modified")
                        .build());
            }
        }
        return result;
    }
}