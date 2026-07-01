package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.spi.Chunk;
import com.winning.ihs.agentrt.rag.spi.ChunkOptions;
import com.winning.ihs.agentrt.rag.spi.ParsedDocument;
import com.winning.ihs.agentrt.rag.spi.RagChunker;

import java.util.*;

/**
 * 固定大小 + overlap 切分器。
 * 不做 semantic chunking（成本不抵收益），不跨越 Markdown ## 标题边界。
 */
public class FixedSizeChunker implements RagChunker {

    /** 简单 token 估算：中文约 1.5 字符/token，英文约 4 字符/token。取 3 作为折中。 */
    private static final int CHARS_PER_TOKEN = 3;

    @Override
    public List<Chunk> chunk(ParsedDocument doc, ChunkOptions options) {
        String text = doc.content();
        if (text == null || text.isEmpty()) return List.of();

        int targetChars = options.sizeTokens() * CHARS_PER_TOKEN;
        int overlapChars = options.overlapTokens() * CHARS_PER_TOKEN;

        // 按 ## 标题分段
        List<String> sections = splitByHeadings(text);

        List<Chunk> chunks = new ArrayList<>();
        int seq = 0;

        for (String section : sections) {
            if (section.trim().isEmpty()) continue;

            // 计算当前段需要多少块
            int start = 0;
            while (start < section.length()) {
                int end = Math.min(start + targetChars, section.length());
                // 尝试在句号/换行处断开（不在词中截断）
                if (end < section.length()) {
                    end = findBreakPoint(section, start, end);
                }

                String chunkText = section.substring(start, end).trim();
                if (!chunkText.isEmpty()) {
                    int tokCount = estimateTokens(chunkText);
                    chunks.add(new Chunk(seq++, chunkText, null, tokCount, doc.metadata()));
                }

                start = end - overlapChars;
                if (start < 0) start = 0;
                if (end >= section.length()) break;  // 已消费完毕
            }
        }

        return chunks;
    }

    /** 按 "## " 或 "^# " 开头的行切分章节。 */
    private List<String> splitByHeadings(String text) {
        List<String> sections = new ArrayList<>();
        String[] lines = text.split("\\n");
        StringBuilder current = new StringBuilder();

        for (String line : lines) {
            if (line.trim().matches("^#{1,6}\\s.*") && !current.isEmpty()) {
                sections.add(current.toString());
                current = new StringBuilder();
            }
            current.append(line).append("\n");
        }
        if (!current.isEmpty()) {
            sections.add(current.toString());
        }
        return sections;
    }

    /** 在句号/换行附近断开。 */
    private int findBreakPoint(String text, int start, int end) {
        // 向后搜索最近的句号/换行
        for (int i = end; i > start + targetChars() / 2; i--) {
            char c = text.charAt(i);
            if (c == '.' || c == '。' || c == '\n' || c == '！' || c == '？' || c == '!') {
                return i + 1;
            }
        }
        return end;
    }

    private int targetChars() {
        return 500 * CHARS_PER_TOKEN;
    }

    private int estimateTokens(String text) {
        return Math.max(1, text.length() / CHARS_PER_TOKEN);
    }
}
