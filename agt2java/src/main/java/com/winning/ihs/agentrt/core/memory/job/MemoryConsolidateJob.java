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
        List<Long> archivedIds = new ArrayList<>();

        for (String chapter : CHAPTERS) {
            // 检查主动写入保护
            if (isChapterRecentlyWritten(currentContent, chapter, cfg.getActiveWriteProtectionDays())) {
                continue;
            }

            // 筛选与该章节相关的短期记忆（简单关键词匹配 + embedding 相似度）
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
        for (Long id : archivedIds) {
            MemoryService.INSTANCE.getStore().archiveById(id);
            totalArchived++;
        }

        if (totalArchived > 0) {
            log.info("MemoryConsolidateJob: {}/{} → archived {} short-term memories", userId, scope, totalArchived);
        }
        return totalArchived;
    }

    private boolean isChapterRecentlyWritten(String fullContent, String chapter, int protectionDays) {
        // 简化实现：检查画像的 updatedAt 是否在保护期内
        // 更精确的实现需要记录每个章节的最后写入时间
        return false; // 暂不启用主动写入保护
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

    private List<Memory> findRelevantShortTerm(List<Memory> shortTerm, String chapter, String chapterContent, double threshold) {
        // 简单关键词匹配：章节名 + 章节内容中的关键词
        List<String> keywords = new ArrayList<>();
        keywords.add(chapter);
        // 从章节内容提取关键词（简化：取前几个名词）
        if (chapterContent.length() > 10) {
            keywords.add(chapterContent.substring(0, Math.min(20, chapterContent.length())));
        }

        List<Memory> relevant = new ArrayList<>();
        for (Memory m : shortTerm) {
            String content = m.getContent().toLowerCase();
            for (String kw : keywords) {
                if (content.contains(kw.toLowerCase())) {
                    relevant.add(m);
                    break;
                }
            }
        }

        // 如果关键词匹配太少，取所有教训（教训通常与画像相关）
        if (relevant.size() < 2) {
            for (Memory m : shortTerm) {
                if (m.getType() == MemoryType.PROJECT_LESSON && !relevant.contains(m)) {
                    relevant.add(m);
                }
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
