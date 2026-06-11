package com.winning.ihs.agentrt.sess.flow;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.core.project.Vcs;
import com.winning.ihs.agentrt.base.utils.Bus;
import com.winning.ihs.agentrt.base.utils.BusEvent;
import com.winning.ihs.agentrt.msg.schema.MessageSchema;
import com.winning.ihs.agentrt.core.project.Snapshot;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.service.SessionService;
import com.winning.ihs.agentrt.chat.compact.CompactService;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;


// 会话回退逻辑，提供回退和取消回退操作，对应 TS 侧的 SessionRevert.ts
public class SessionRevert {

    private static final Logger log = LoggerFactory.getLogger(SessionRevert.class); // 日志记录器

    // 会话差异事件定义，用于发布回退产生的文件差异
    public static final BusEvent.Definition<SessionDiffEvent.DiffPayload> EventDiff =
            BusEvent.define("session.diff", SessionDiffEvent.DiffPayload.class);

    // 判断分片是否为有效类型（TEXT 或 TOOL）
    private static boolean hasUsefulPartType(MessagePart item) {
        return item.getType() == MsgPartType.TEXT || item.getType() == MsgPartType.TOOL;
    }

    // 为会话目录创建快照，用于回退时恢复文件状态
    private static String trackSnapshot(String sessionID) {
        Session session = SessionService.INSTANCE.getById(sessionID);
        String directory = session != null ? session.getDirectory() : null;
        if (directory != null) {
            return Snapshot.track(sessionID, directory);
        }
        return null;
    }

    // 收集回退点之后所有 PATCH 分片中涉及的文件路径
    private static List<String> collectFilesToRevert(List<ChatMessage> messages, String messageID) {
        List<String> filesToRevert = new ArrayList<>();
        boolean afterRevertPoint = false;

        for (ChatMessage msg : messages) {
            if (msg.getInfo().getId().equals(messageID)) {
                afterRevertPoint = true;
            }
            if (afterRevertPoint) {
                for (MessagePart part : msg.getParts()) {
                    if (part.getType() == MsgPartType.PATCH && part.getFiles() != null) {
                        filesToRevert.addAll(part.getFiles());
                    }
                }
            }
        }
        return filesToRevert;
    }

    // 使用 VCS 对指定文件执行版本回退
    private static void executeRevert(String directory, List<String> filesToRevert) {
        if (directory != null && !filesToRevert.isEmpty()) {
            for (String filePath : filesToRevert) {
                Vcs.revert(directory, filePath);
            }
        }
    }

    // 执行回退操作：追踪快照 -> 收集文件 -> 执行回退 -> 计算差异 -> 清理消息 -> 发布事件
    public static RevertMarker revert(RevertInput input) {
        log.info("reverting session", Map.of("sessionID", input.getSessionID()));

        Session session = SessionService.INSTANCE.getById(input.getSessionID());
        String directory = session != null ? session.getDirectory() : null;

        // Track snapshot
        String snapshotId = trackSnapshot(input.getSessionID());

        // Collect files to revert
        List<ChatMessage> messages = MessageService.INSTANCE.getMessages(input.getSessionID());
        List<String> filesToRevert = collectFilesToRevert(messages, input.getMessageID());

        // Execute revert
        executeRevert(directory, filesToRevert);

        // Compute diff
        List<SessionDiffEvent.FileDiff> diffs = List.of();
        if (snapshotId != null) {
            diffs = Snapshot.diff(snapshotId);
        }

        // Build revert marker
        RevertMarker marker = RevertMarker.builder()
                .messageID(input.getMessageID())
                .partID(input.getPartID())
                .snapshot(snapshotId)
                .diff(diffs.isEmpty() ? "" : diffs.toString())
                .build();

        // Cleanup messages
        cleanup(input.getSessionID(), marker, messages);

        // 回退后清除压缩上下文，避免 lastOriginalMsgId 指向已删除的消息
        CompactService.INSTANCE.clear(input.getSessionID());

        // Publish diff event
        Bus.publish(EventDiff, SessionDiffEvent.DiffPayload.builder()
                .sessionID(input.getSessionID())
                .diffs(diffs)
                .build());

        log.info("revert completed", Map.of("sessionID", input.getSessionID(),
                "filesReverted", filesToRevert.size()));
        return marker;
    }

    // 执行取消回退操作：恢复上次回退前的快照
    public static boolean unrevert(String sessionID) {
        log.info("unreverting session", Map.of("sessionID", sessionID));

        Session session = SessionService.INSTANCE.getById(sessionID);
        if (session == null) {
            log.warn("Session not found for unrevert: {}", sessionID);
            return false;
        }

        String lastRevertSnapshot = lastRevertSnapshotMap.get(sessionID);
        if (lastRevertSnapshot != null) {
            boolean restored = Snapshot.restore(lastRevertSnapshot);
            if (restored) {
                lastRevertSnapshotMap.remove(sessionID);
                log.info("unrevert completed, snapshot restored", Map.of("sessionID", sessionID));
            }
            return restored;
        }

        log.info("no revert marker found, unrevert skipped", Map.of("sessionID", sessionID));
        return false;
    }

    // 存储最近回退快照标识的映射（会话ID -> 快照ID）
    private static final Map<String, String> lastRevertSnapshotMap =
            new java.util.concurrent.ConcurrentHashMap<>();

    // 将回退快照标识存入映射，用于后续取消回退
    public static void storeRevertSnapshot(String sessionID, String snapshotId) {
        if (snapshotId != null) {
            lastRevertSnapshotMap.put(sessionID, snapshotId);
        }
    }

    // 回退后清理消息：删除回退点之后的消息，发布移除事件
    public static void cleanup(String sessionID, RevertMarker revertMarker,
                               List<ChatMessage> messages) {
        if (revertMarker == null) return;

        log.info("cleanup after revert", Map.of("sessionID", sessionID));

        // Split messages at revert boundary
        // 在回退边界处分割消息为保留列表和移除列表
        List<ChatMessage> preserve = new ArrayList<>();
        List<ChatMessage> remove = new ArrayList<>();
        boolean foundBoundary = false;

        for (ChatMessage msg : messages) {
            if (msg.getInfo().getId().equals(revertMarker.getMessageID())) {
                foundBoundary = true;
            }
            if (foundBoundary) {
                remove.add(msg);
            } else {
                preserve.add(msg);
            }
        }

        // 对每条移除的消息发布移除事件
        for (ChatMessage msg : remove) {
            MessageSchema.RemovedEventPayload payload = new MessageSchema.RemovedEventPayload();
            payload.sessionID = sessionID;
            payload.messageID = msg.getInfo().getId();
            Bus.publish(MessageSchema.Removed, payload);
        }

        // Handle partial message cleanup (partID)
        cleanupParts(sessionID, revertMarker, preserve);

        log.info("cleanup completed", Map.of("sessionID", sessionID));
    }

    // 清理保留消息中回退分片之后的部分分片
    private static void cleanupParts(String sessionID, RevertMarker revertMarker,
                                     List<ChatMessage> preserve) {
        if (revertMarker.getPartID() == null || preserve.isEmpty()) return;

        ChatMessage last = preserve.get(preserve.size() - 1);
        boolean foundPart = false;

        for (MessagePart part : last.getParts()) {
            if (part.getId().equals(revertMarker.getPartID())) {
                foundPart = true;
            }
            if (foundPart) {
                MessageSchema.PartRemovedEventPayload payload =
                        new MessageSchema.PartRemovedEventPayload();
                payload.sessionID = sessionID;
                payload.messageID = last.getInfo().getId();
                payload.partID = part.getId();
                Bus.publish(MessageSchema.PartRemoved, payload);
            }
        }
    }
}
