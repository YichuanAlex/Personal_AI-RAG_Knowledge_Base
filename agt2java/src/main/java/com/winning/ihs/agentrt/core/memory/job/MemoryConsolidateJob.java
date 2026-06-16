package com.winning.ihs.agentrt.core.memory.job;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.core.memory.MemoryType;
import com.winning.ihs.agentrt.core.provider.ChatModelFactory;
import com.winning.ihs.agentrt.job.execute.ExecutionContext;
import com.winning.ihs.agentrt.job.execute.JobHandler;
import com.winning.ihs.agentrt.job.execute.JobResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

@Component
public class MemoryConsolidateJob implements JobHandler {
    private static final Logger log = LoggerFactory.getLogger(MemoryConsolidateJob.class);

    private static final String[] CHAPTERS = {"概况与架构", "技术栈与决策", "协作与流程", "进展与里程碑"};

    private static final String CONSOLIDATE_PROMPT = """
        你是一个项目画像整理助手。请将以下「短期记忆条目」合并进已有的画像章节内容中。
        规则：
        1. 保持章节主题一致，只添加相关内容
        2. 同一事实新版覆盖旧版
        3. 仅出现1次的流水不纳入画像
        4. 教训中的经验可以纳入
        5. 输出更新后的完整章节内容（不要输出其他说明）

        当前章节「%s」内容：
        %s

        待合并的短期记忆：
        %s

        请输出更新后的章节内容：
        """;

    @Override
    public String handlerName() { return "memory.consolidate"; }

    @Override
    public JobResult execute(ExecutionContext ctx) {
        if (MemoryService.INSTANCE == null) return JobResult.fail("MemoryService not initialized");

        MemoryConfig.ConsolidateConfig cfg = AgentRTProp.INSTANCE.getMemory().getJobs().getConsolidate();
        if (!cfg.isEnabled()) return JobResult.success("MemoryConsolidateJob disabled");

        log.info("MemoryConsolidateJob started");
        int totalConsolidated = 0;
        int groupsProcessed = 0;

        try {
            // 1. 获取所有有短期记忆的 workspace 分组
            List<String[]> groups = MemoryService.INSTANCE.getStore().findDistinctWorkspaceGroups();
            log.info("MemoryConsolidateJob: found {} workspace groups", groups.size());

            for (String[] group : groups) {
                String userId = group[0];
                String scope = group[1];

                try {
                    int consolidated = processGroup(userId, scope, cfg);
                    totalConsolidated += consolidated;
                    if (consolidated > 0) groupsProcessed++;
                } catch (Exception e) {
                    log.warn("MemoryConsolidateJob: group {}/{} failed: {}", userId, scope, e.getMessage());
                }
            }

            String summary = String.format("processed %d groups, consolidated %d memories into portrait", groupsProcessed, totalConsolidated);
            log.info("MemoryConsolidateJob completed: {}", summary);
            return JobResult.success(summary);
        } catch (Exception e) {
            log.error("MemoryConsolidateJob failed: {}", e.getMessage());
            return JobResult.fail(e.getMessage());
        }
    }

    private int processGroup(String userId, String scope, MemoryConfig.ConsolidateConfig cfg) {
        // 2. 获取 ACTIVE 短期记忆
        List<Memory> shortTerm = MemoryService.INSTANCE.getStore().findActiveShortTerm(userId, scope);
        if (shortTerm.size() < cfg.getMinEntriesToConsolidate()) return 0;

        // 3. 获取/初始化画像
        Memory portrait = MemoryService.INSTANCE.getPortrait(userId, scope);
        if (portrait == null) {
            // 初始化空画像
            MemoryService.INSTANCE.updatePortraitChapter(userId, scope, CHAPTERS[0], "");
            portrait = MemoryService.INSTANCE.getPortrait(userId, scope);
        }
        if (portrait == null) return 0;

        // 4. 逐章节处理
        int totalArchived = 0;
        String currentContent = portrait.getContent() != null ? portrait.getContent() : "";
        List<String> archivedIds = new ArrayList<>();

        for (String chapter : CHAPTERS) {
            // 检查主动写入保护
            if (isChapterRecentlyWritten(portrait, chapter, cfg.getActiveWriteProtectionDays())) {
                continue;
            }

            // 筛选与该章节相关的短期记忆（embedding cosine 相似度 > threshold）
            String chapterContent = extractChapterContent(currentContent, chapter);
            List<Memory> relevant = findRelevantShortTerm(shortTerm, chapter, chapterContent, cfg.getRelevanceThreshold());
            if (relevant.isEmpty()) continue;

            // LLM 合并
            String updatedContent = consolidateWithLlm(chapter, chapterContent, relevant);
            if (updatedContent == null || updatedContent.isBlank()) continue;

            // 更新画像章节
            MemoryService.INSTANCE.updatePortraitChapter(userId, scope, chapter, updatedContent);

            // 标记已合并的短期记忆
            for (Memory m : relevant) {
                if (!archivedIds.contains(m.getId())) {
                    archivedIds.add(m.getId());
                }
            }
        }

        // 5. 归档被合并的短期记忆
        for (String id : archivedIds) {
            MemoryService.INSTANCE.getStore().archiveById(id);
            totalArchived++;
        }

        // 6. 更新画像 metadata（记录 lastConsolidateAt + 递增未合并章节的天数）
        if (totalArchived > 0 || portrait != null) {
            Memory portraitUpdated = MemoryService.INSTANCE.getPortrait(userId, scope);
            if (portraitUpdated != null) {
                java.util.Map<String, Object> metaMap = MemoryService.INSTANCE.parseMetadataJson(portraitUpdated.getMetadata());
                metaMap.put("lastConsolidateAt", Instant.now().toEpochMilli());

                // 递增未被合并的章节天数（沉淀不等于主动写入，天数继续增长）
                java.util.Map<String, Object> daysAgo = metaMap.get("chapterUpdatedDaysAgo") instanceof java.util.Map
                    ? (java.util.Map<String, Object>) metaMap.get("chapterUpdatedDaysAgo")
                    : new java.util.LinkedHashMap<>();
                for (String ch : CHAPTERS) {
                    Object val = daysAgo.get(ch);
                    if (val != null) {
                        int currentDays = ((Number) val).intValue();
                        daysAgo.put(ch, currentDays + 1);
                    }
                }
                metaMap.put("chapterUpdatedDaysAgo", daysAgo);

                portraitUpdated.setMetadata(MemoryService.INSTANCE.toJsonString(metaMap));
                MemoryService.INSTANCE.getStore().update(portraitUpdated);
            }
            log.info("MemoryConsolidateJob: {}/{} → archived {} short-term memories", userId, scope, totalArchived);
        }
        return totalArchived;
    }

    /**
     * 主动写入保护：检查画像章节是否在近期被主动写入过。
     * Spec §5.3：「该章节 7 天内有 ACTIVE 主动写入 → 跳过」
     *
     * 通过画像 metadata.chapterUpdatedDaysAgo 判断：
     * 如果某章节的天数 ≤ protectionDays，说明近期有主动写入，沉淀应跳过。
     */
    private boolean isChapterRecentlyWritten(Memory portrait, String chapter, int protectionDays) {
        if (portrait == null || portrait.getMetadata() == null || portrait.getMetadata().isBlank()) return false;

        try {
            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            java.util.Map<String, Object> meta = mapper.readValue(portrait.getMetadata(), java.util.Map.class);
            Object daysAgoObj = meta.get("chapterUpdatedDaysAgo");
            if (!(daysAgoObj instanceof java.util.Map)) return false;

            java.util.Map<String, Object> daysAgo = (java.util.Map<String, Object>) daysAgoObj;
            Object chapterDaysObj = daysAgo.get(chapter);
            if (chapterDaysObj == null) return false;

            int chapterDays = ((Number) chapterDaysObj).intValue();
            return chapterDays <= protectionDays;
        } catch (Exception e) {
            log.warn("Failed to parse portrait metadata for write protection: {}", e.getMessage());
            return false;
        }
    }

    private String extractChapterContent(String fullContent, String chapter) {
        if (fullContent == null) return "";
        String marker = "## " + chapter;
        String[] sections = fullContent.split("(?=\\n## |^## )", -1);
        for (String section : sections) {
            String trimmed = section.stripLeading();
            if (trimmed.startsWith(marker)) {
                return trimmed.substring(marker.length()).trim();
            }
        }
        return "";
    }

    /**
     * 用 embedding cosine 相似度筛选与章节相关的短期记忆。
     * Spec §5.3：「筛选相关短期记忆（cosine > 0.5）」
     *
     * 1. 将章节名 + 章节内容拼接后生成 embedding
     * 2. 对已加载的短期记忆逐条计算 cosine similarity
     * 3. 过滤 > threshold 的条目
     * 4. embedding 不可用时降级到关键词匹配
     */
    private List<Memory> findRelevantShortTerm(List<Memory> shortTerm, String chapter, String chapterContent, double threshold) {
        String queryText = chapter + " " + (chapterContent != null && !chapterContent.isBlank() ? chapterContent : "");
        float[] chapterEmbedding = MemoryService.INSTANCE.generateEmbeddingPublic(queryText);

        if (chapterEmbedding != null && chapterEmbedding.length > 0) {
            // 用 cosine similarity 精确过滤（Spec: cosine > threshold）
            List<Memory> relevant = new ArrayList<>();
            for (Memory m : shortTerm) {
                if (m.getEmbeddingVector() != null && m.getEmbeddingVector().length > 0) {
                    double similarity = MemoryService.computeCosineSimilarity(chapterEmbedding, m.getEmbeddingVector());
                    if (similarity > threshold) {
                        relevant.add(m);
                    }
                }
            }
            return relevant;
        }

        // embedding 不可用时降级：关键词 substring 匹配
        log.debug("ConsolidateJob: embedding unavailable for chapter '{}', falling back to keyword matching", chapter);
        String lowerChapter = chapter.toLowerCase();
        List<Memory> relevant = new ArrayList<>();
        for (Memory m : shortTerm) {
            if (m.getContent().toLowerCase().contains(lowerChapter)) {
                relevant.add(m);
            }
        }
        return relevant;
    }

    private String consolidateWithLlm(String chapter, String chapterContent, List<Memory> shortTerm) {
        ChatModel chatModel = ChatModelFactory.INSTANCE.getDefaultChatModel();
        if (chatModel == null) {
            log.warn("MemoryConsolidateJob: no ChatModel available");
            return null;
        }

        StringBuilder shortTermText = new StringBuilder();
        for (Memory m : shortTerm) {
            shortTermText.append("- [").append(m.getMemoryType()).append("] ")
                .append(m.getContent()).append("\n");
        }

        String prompt = String.format(CONSOLIDATE_PROMPT, chapter,
            chapterContent.isEmpty() ? "（空）" : chapterContent,
            shortTermText.toString());

        try {
            ChatResponse response = chatModel.call(new Prompt(List.of(new UserMessage(prompt))));
            if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
                return null;
            }
            String text = response.getResult().getOutput().getText();
            return text != null ? text.trim() : null;
        } catch (Exception e) {
            log.warn("MemoryConsolidateJob LLM call failed: {}", e.getMessage());
            return null;
        }
    }
}
