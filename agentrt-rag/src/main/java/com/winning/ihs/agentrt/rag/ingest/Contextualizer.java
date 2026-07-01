package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.spi.Chunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;

import java.util.ArrayList;
import java.util.List;

/**
 * Contextual chunking 上下文前缀生成器。
 * <p>
 * 对每个 chunk 用 LLM 生成 ≤1 句上下文前缀（解释该片段属于哪个文档/哪个章节），
 * 写入 chunk.contextPrefix。Anthropic contextual retrieval 方案，
 * 降低"孤块无上下文导致检索失败"的概率。
 * </p>
 * <p>
 * 失败不阻断摄入——降级为空前缀。ChatClient 不可用时自动跳过。
 * </p>
 */
public class Contextualizer {

    private static final Logger log = LoggerFactory.getLogger(Contextualizer.class);

    /** 默认 prompt 模板 —— 让 LLM 用一句话解释这个 chunk 在文档中的位置。 */
    private static final String DEFAULT_PROMPT =
            "<document_title>%s</document_title>\n<chunk_text>%s</chunk_text>\n\n" +
            "请用一句话（不超过 80 个字）描述以上文本片段在文档《%s》中的位置和主题。只输出描述，不要加任何前缀。";

    private final ChatClient.Builder chatClientBuilder;
    private final RagProperties properties;

    public Contextualizer(ChatClient.Builder chatClientBuilder, RagProperties properties) {
        this.chatClientBuilder = chatClientBuilder;
        this.properties = properties;
    }

    /**
     * 为每个 chunk 生成上下文前缀。输入和输出大小相同（索引一一对应）。
     * 批量调用LLM——多个chunk合并为一次prompt批量处理，减少API调用次数。
     * ChatClient 不可用或 LLM 失败时，对应位置返回 null（不阻断摄入）。
     */
    public List<String> contextualize(List<Chunk> chunks, String docTitle) {
        if (chatClientBuilder == null || chunks.isEmpty()) {
            return chunks.stream().map(c -> (String) null).toList();
        }

        String promptTemplate = properties.getChunk().getContextual().getPromptTemplate();
        if (promptTemplate == null || promptTemplate.isEmpty()) {
            promptTemplate = DEFAULT_PROMPT;
        }

        int maxChars = properties.getChunk().getContextual().getMaxPrefixTokens() * 3;
        try {
            // 批量prompt——50个chunk→1次LLM调用
            return contextualizeBatch(chunks, docTitle, promptTemplate, maxChars);
        } catch (Exception e) {
            log.warn("Contextualizer batch failed, falling back to per-chunk: {}", e.getMessage());
            return contextualizeFallback(chunks, docTitle, promptTemplate, maxChars);
        }
    }

    private List<String> contextualizeBatch(List<Chunk> chunks, String docTitle, String promptTemplate, int maxChars) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < chunks.size(); i++) {
            Chunk c = chunks.get(i);
            sb.append(String.format("[%d] " + promptTemplate + "\n\n", i, docTitle, c.content(), docTitle));
        }
        sb.append("请为以上每个[编号]的文本片段，各输出一句话上下文描述，每行一个描述，按编号顺序。");

        ChatClient client = chatClientBuilder.build();
        String result = client.prompt().user(sb.toString()).call().content();
        if (result == null || result.isBlank()) throw new RuntimeException("empty batch result");

        String[] lines = result.split("\\n");
        List<String> prefixes = new ArrayList<>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            if (i < lines.length && !lines[i].trim().isEmpty()) {
                String line = lines[i].trim();
                prefixes.add(line.length() > maxChars ? line.substring(0, maxChars) : line);
            } else {
                prefixes.add(null);
            }
        }
        long count = prefixes.stream().filter(p -> p != null).count();
        log.info("Contextualizer (batch): {} prefixes for {} chunks in doc '{}'", count, chunks.size(), docTitle);
        return prefixes;
    }

    private List<String> contextualizeFallback(List<Chunk> chunks, String docTitle, String promptTemplate, int maxChars) {
        List<String> prefixes = new ArrayList<>(chunks.size());
        ChatClient client = chatClientBuilder.build();
        for (Chunk chunk : chunks) {
            try {
                String prompt = String.format(promptTemplate, docTitle, chunk.content(), docTitle);
                String prefix = client.prompt().user(prompt).call().content();
                if (prefix != null && !prefix.isBlank()) {
                    if (prefix.length() > maxChars) prefix = prefix.substring(0, maxChars);
                    prefixes.add(prefix.trim());
                } else {
                    prefixes.add(null);
                }
            } catch (Exception e) {
                log.debug("Contextualizer fallback failed chunk seq={}: {}", chunk.seq(), e.getMessage());
                prefixes.add(null);
            }
        }
        log.info("Contextualizer (fallback): {} prefixes for {} chunks",
                prefixes.stream().filter(p -> p != null).count(), chunks.size());
        return prefixes;
    }
}
