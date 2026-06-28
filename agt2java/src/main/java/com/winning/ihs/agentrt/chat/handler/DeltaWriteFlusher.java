package com.winning.ihs.agentrt.chat.handler;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.PermissionService;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import com.winning.ihs.agentrt.core.gurad.DgSpacePathGuard;
import com.winning.ihs.agentrt.msg.part.ToolState;
import com.winning.ihs.agentrt.tools.file.FsPathHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * write / write_content 流式增量落盘；write_begin 流式 path 到达时创建空文件并登记会话路径。
 */
final class DeltaWriteFlusher {

    private static final Logger log = LoggerFactory.getLogger(DeltaWriteFlusher.class);
    private static final int MIN_CHARS = 256;
    private static final int DEBOUNCE_MS = 500;

    private static final ConcurrentHashMap<String, FlushState> STATES = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, BeginState> BEGIN_STATES = new ConcurrentHashMap<>();

    private DeltaWriteFlusher() {}

    static boolean isContentFlushTool(String toolName) {
        return "write".equals(toolName) || "write_content".equals(toolName);
    }

    static Map<String, Object> enrichContentInput(String sessionId, Map<String, Object> pendingInput) {
        if (pendingInput == null) {
            return Map.of();
        }
        if (!pickPath(pendingInput).isBlank()) {
            return pendingInput;
        }
        String path = WriteSessionState.pathFor(sessionId);
        if (path.isBlank()) {
            return pendingInput;
        }
        Map<String, Object> merged = new LinkedHashMap<>(pendingInput);
        merged.put("path", path);
        merged.put("filePath", path);
        return merged;
    }

    static void maybeFlushBegin(String callId,
                                Map<String, Object> pendingInput,
                                String raw,
                                ProcessorContext ctx) {
        String path = pickPath(pendingInput);
        if (path.isBlank()) {
            return;
        }
        String sessionId = ctx.getSessionID();
        String stateKey = sessionId + "|begin|" + callId;
        BeginState state = BEGIN_STATES.computeIfAbsent(stateKey, k -> new BeginState());
        if (state.permissionDenied) {
            return;
        }

        Path target;
        try {
            target = FsPathHelper.resolveWritePath(path);
        } catch (DgSpacePathGuard.ForbiddenPathException e) {
            // 流式增量阶段 path 可能尚未读完整（如 "/Users/k"），不应据此永久置位 permissionDenied；
            // 仅跳过本次增量，等后续 delta 拿到更完整的 path 再试。真正非法的最终路径由 WriteBeginTool 兜底报错。
            log.debug("Incremental write_begin skip (path may be partial): path={}, reason={}", path, e.getMessage());
            return;
        }

        String targetKey = absoluteKey(target);
        if (targetKey.equals(state.flushedPathKey)) {
            return;
        }
        // 流式 path 逐步补全（如 "周" → "周朝历史" → "周朝历史文章.md"）：每变化一次，
        // 删除上一轮增量留下的空孤儿文件，避免工作空间残留一堆半截文件名。
        // 仅当孤儿仍为空文件时才删，避免误删已被 write_content 填充的内容。
        if (state.flushedPathKey != null && state.orphanDeletable) {
            try {
                Path orphan = Path.of(state.flushedPathKey);
                if (Files.exists(orphan) && Files.size(orphan) == 0) {
                    Files.delete(orphan);
                    ctx.emit("workspace.file.updated", Map.of(
                            "sessionID", sessionId,
                            "path", state.flushedPathKey,
                            "deleted", true
                    ));
                    log.debug("Incremental write_begin orphan removed: session={}, path={}", sessionId, orphan);
                }
            } catch (IOException e) {
                log.debug("Incremental write_begin orphan delete failed: path={}, error={}",
                        state.flushedPathKey, e.getMessage());
            }
        }
        if (!state.permissionChecked) {
            state.permissionChecked = true;
            PermissionResult perm = checkWritePermission(callId, path, pendingInput, raw, ctx);
            if (perm != null && perm.type == PermissionResultType.DENY) {
                state.permissionDenied = true;
                return;
            }
        }

        try {
            Path parent = target.getParent();
            if (parent != null && !Files.isDirectory(parent)) {
                Files.createDirectories(parent);
            }
            boolean existedBefore = Files.exists(target);
            Files.writeString(target, "");
            WriteSessionState.set(sessionId, path, targetKey);
            state.flushedPathKey = targetKey;
            state.orphanDeletable = !existedBefore;
            ctx.emit("workspace.file.updated", Map.of(
                    "sessionID", sessionId,
                    "path", target.toString()
            ));
            log.debug("Incremental write_begin flush: session={}, callId={}, path={}", sessionId, callId, target);
        } catch (IOException e) {
            log.warn("Incremental write_begin flush failed: path={}, error={}", path, e.getMessage());
        }
    }

    static void maybeFlush(String callId,
                           String toolName,
                           Map<String, Object> pendingInput,
                           String raw,
                           ProcessorContext ctx) {
        if (!isContentFlushTool(toolName) || pendingInput == null || pendingInput.isEmpty()) {
            return;
        }
        Map<String, Object> input = enrichContentInput(ctx.getSessionID(), pendingInput);
        String path = pickPath(input);
        String content = stringValue(input.get("content"));
        if (path.isBlank() || content.length() < MIN_CHARS) {
            return;
        }

        String sessionId = ctx.getSessionID();
        String stateKey = sessionId + "|" + callId;
        FlushState state = STATES.computeIfAbsent(stateKey, k -> new FlushState());
        if (state.permissionDenied) {
            return;
        }

        Path target;
        try {
            target = FsPathHelper.resolveWritePath(path);
        } catch (DgSpacePathGuard.ForbiddenPathException e) {
            state.permissionDenied = true;
            log.warn("Incremental write flush forbidden: path={}, reason={}", path, e.getMessage());
            return;
        }

        String targetKey = absoluteKey(target);
        boolean pathChanged = state.hasPathChanged(targetKey);
        if (pathChanged) {
            state.deleteOrphanFromPathSwitch(ctx, sessionId);
            state.resetForNewPath();
        }

        long now = System.currentTimeMillis();
        if (!state.shouldFlush(content.length(), now, pathChanged)) {
            return;
        }
        if (!state.permissionChecked || pathChanged) {
            state.permissionChecked = true;
            PermissionResult perm = checkWritePermission(callId, path, input, raw, ctx);
            if (perm != null && perm.type == PermissionResultType.DENY) {
                state.permissionDenied = true;
                log.info("Incremental write flush skipped: permission denied for path={}", path);
                return;
            }
        }

        try {
            Path parent = target.getParent();
            if (parent != null && !Files.isDirectory(parent)) {
                Files.createDirectories(parent);
            }
            boolean existedBefore = Files.exists(target);
            Files.writeString(target, content);
            state.recordFlush(targetKey, content.length(), now, existedBefore);
            ctx.emit("workspace.file.updated", Map.of(
                    "sessionID", sessionId,
                    "path", target.toString()
            ));
            log.debug("Incremental write flush: session={}, callId={}, tool={}, path={}, chars={}",
                    sessionId, callId, toolName, target, content.length());
        } catch (IOException e) {
            log.warn("Incremental write flush failed: path={}, error={}", path, e.getMessage());
        }
    }

    static void clearSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        String prefix = sessionId + "|";
        STATES.keySet().removeIf(key -> key.startsWith(prefix));
        BEGIN_STATES.keySet().removeIf(key -> key.startsWith(sessionId + "|begin|"));
        // 保留 WriteSessionState：write_begin 与 write_content 常跨 LLM 轮次，在 write_content 成功前不得清空
    }

    private static PermissionResult checkWritePermission(String callId,
                                                         String path,
                                                         Map<String, Object> pendingInput,
                                                         String raw,
                                                         ProcessorContext ctx) {
        if (PermissionService.INSTANCE == null) {
            return null;
        }
        MessagePart part = ctx.getToolcalls().get(callId);
        String toolName = part != null && part.getTool() != null ? part.getTool() : "write";
        Long startTime = part != null && part.getState() != null ? part.getState().getStartTime() : null;
        if (startTime == null) {
            startTime = System.currentTimeMillis();
        }
        Map<String, Object> permInput = new LinkedHashMap<>(pendingInput);
        permInput.put("path", path);
        permInput.put("filePath", path);
        ToolState toolState = ToolState.builder()
                .status(ToolState.ToolStatus.PENDING)
                .input(permInput)
                .raw(raw != null ? raw : "")
                .startTime(startTime)
                .build();
        return PermissionGate.checkIncrementalFlush(toolName, toolState, ctx);
    }

    private static String pickPath(Map<String, Object> input) {
        String filePath = stringValue(input.get("filePath"));
        if (!filePath.isBlank()) {
            return filePath;
        }
        return stringValue(input.get("path"));
    }

    private static String stringValue(Object value) {
        return value instanceof String s ? s : "";
    }

    private static String absoluteKey(Path target) {
        return target.toAbsolutePath().normalize().toString();
    }

    private static final class BeginState {
        private String flushedPathKey;
        private boolean orphanDeletable;
        private boolean permissionChecked;
        private boolean permissionDenied;
    }

    private static final class FlushState {
        private int lastFlushedLength;
        private long lastFlushAt;
        private boolean permissionChecked;
        private boolean permissionDenied;
        private String lastFlushedAbsolutePath;
        private boolean orphanDeletable;

        boolean hasPathChanged(String targetKey) {
            return lastFlushedAbsolutePath != null && !lastFlushedAbsolutePath.equals(targetKey);
        }

        void deleteOrphanFromPathSwitch(ProcessorContext ctx, String sessionId) {
            if (!orphanDeletable || lastFlushedAbsolutePath == null) {
                return;
            }
            try {
                Path orphan = Path.of(lastFlushedAbsolutePath);
                if (Files.deleteIfExists(orphan)) {
                    ctx.emit("workspace.file.updated", Map.of(
                            "sessionID", sessionId,
                            "path", lastFlushedAbsolutePath,
                            "deleted", true
                    ));
                    log.debug("Incremental write orphan removed: session={}, path={}", sessionId, orphan);
                }
            } catch (IOException e) {
                log.warn("Incremental write orphan delete failed: path={}, error={}",
                        lastFlushedAbsolutePath, e.getMessage());
            }
        }

        void resetForNewPath() {
            lastFlushedLength = 0;
            lastFlushAt = 0;
            orphanDeletable = false;
        }

        boolean shouldFlush(int contentLength, long now, boolean pathChanged) {
            if (contentLength < MIN_CHARS) {
                return false;
            }
            if (pathChanged) {
                return true;
            }
            if (lastFlushedLength == 0) {
                return true;
            }
            if (contentLength <= lastFlushedLength) {
                return false;
            }
            if (contentLength - lastFlushedLength >= MIN_CHARS) {
                return true;
            }
            return now - lastFlushAt >= DEBOUNCE_MS;
        }

        void recordFlush(String targetKey, int contentLength, long now, boolean existedBefore) {
            if (lastFlushedAbsolutePath == null || !lastFlushedAbsolutePath.equals(targetKey)) {
                orphanDeletable = !existedBefore;
            }
            lastFlushedAbsolutePath = targetKey;
            lastFlushedLength = contentLength;
            lastFlushAt = now;
        }
    }
}
