package com.winning.ihs.agentrt.sess.content;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.sess.flow.SessionDiffEvent;
import com.winning.ihs.agentrt.sess.flow.SessionRevert;
import com.winning.ihs.agentrt.core.project.Vcs;
import com.winning.ihs.agentrt.base.utils.Bus;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;


/**
 * Session summary — mirrors TS session/action/SessionSummary.ts 1:1.
 */
// 会话摘要服务，对应 TS 侧的 SessionSummary.ts，计算会话变更的增删统计并发布差异事件
public class SessionSummary {

    private static final Logger log = LoggerFactory.getLogger(SessionSummary.class); // 日志记录器

    // ===== 公开方法 =====

    /**
     * Summarize session — mirrors TS SessionSummary.summarize(input).
     */
    // 计算会话摘要统计：收集 PATCH 文件差异，计算增删行数和文件数，发布差异事件
    public static SummaryStats summarize(String sessionID, String messageID,
                                         List<ChatMessage> messages) {
        log.info("summarizing session", Map.of("sessionID", sessionID, "messageID", messageID));

        // 计算差异，从 step-start/step-finish 分片中提取快照并比对
        List<SessionDiffEvent.FileDiff> diffs = computeDiff(messages);

        // 收集所有 PATCH 分片中涉及的文件路径
        Set<String> patchFiles = messages.stream()
                .flatMap(msg -> msg.getParts().stream())
                .filter(part -> part.getType() == MsgPartType.PATCH)
                .filter(part -> part.getFiles() != null)
                .flatMap(part -> part.getFiles().stream())
                .collect(Collectors.toSet());

        // 只保留 PATCH 文件对应的差异记录
        List<SessionDiffEvent.FileDiff> filteredDiffs = diffs.stream()
                .filter(d -> patchFiles.contains(d.getFile()))
                .collect(Collectors.toList());

        // 计算增删行数和文件数统计
        int additions = filteredDiffs.stream().mapToInt(SessionDiffEvent.FileDiff::getAdditions).sum();
        int deletions = filteredDiffs.stream().mapToInt(SessionDiffEvent.FileDiff::getDeletions).sum();
        int files = filteredDiffs.size();

        // 构建摘要统计并发布差异事件
        SummaryStats stats = SummaryStats.builder()
                .additions(additions).deletions(deletions).files(files).build();

        Bus.publish(SessionRevert.EventDiff, SessionDiffEvent.DiffPayload.builder()
                .sessionID(sessionID).diffs(filteredDiffs).build());

        log.info("summary computed", Map.of("sessionID", sessionID));
        return stats;
    }

    /**
     * Compute diff from step-start/step-finish parts — mirrors TS SessionSummary.computeDiff.
     */
    // 从消息中计算差异，查找 step-start 和 step-finish 分片的快照并调用 VCS 比对
    public static List<SessionDiffEvent.FileDiff> computeDiff(List<ChatMessage> messages) {
        String from = null;
        String to = null;

        for (ChatMessage msg : messages) {
            for (MessagePart part : msg.getParts()) {
                if (part.getType() == MsgPartType.STEP_START && part.getSnapshot() != null) {
                    if (from == null) from = part.getSnapshot();
                }
                if (part.getType() == MsgPartType.STEP_FINISH && part.getSnapshot() != null) {
                    to = part.getSnapshot();
                }
            }
        }

        if (from != null && to != null) {
            log.info("computeDiff found snapshots from=" + from + " to=" + to);
            String diffText = Vcs.diff(null);
            if (!diffText.isEmpty()) {
                return DiffParser.parseDiffOutput(diffText);
            }
        }

        return List.of();
    }

    /**
     * Read and fix persisted diffs — mirrors TS SessionSummary.diff(input).
     */
    // 读取并修复持久化的差异，对应 TS 侧的 SessionSummary.diff(input)
    public static List<SessionDiffEvent.FileDiff> diff(String sessionID) {
        log.info("reading persisted diffs sessionID=" + sessionID);
        String diffText = Vcs.diff(null);
        if (!diffText.isEmpty()) {
            return DiffParser.parseDiffOutput(diffText);
        }
        return List.of();
    }

    /**
     * Unquote git-escaped file paths — mirrors TS SessionSummary.unquoteGitPath.
     */
    // 解码 Git 转义文件路径，委托给 GitPathDecoder 处理
    public static String unquoteGitPath(String input) {
        return GitPathDecoder.unquoteGitPath(input);
    }
}