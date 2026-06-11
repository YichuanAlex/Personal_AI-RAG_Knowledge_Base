package com.winning.ihs.agentrt.core.interact;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.project.Storage;

import java.util.*;

/**
 * 文件型交互请求存储 — 对应 TS FileInteractStore.ts 1:1。
 *
 * 使用 Storage.write/read/remove 存储数据，key 格式为 ["interact", sessionID, requestID]。
 * 确保交互数据与会话/消息/片段/待办数据共享同一存储根目录。
 */
public class FileInteractStore implements InteractStore {

    private static final Logger log = LoggerFactory.getLogger(FileInteractStore.class);

    public FileInteractStore() {
        // 无需 baseDir — 所有 I/O 委托 Storage（对应 TS）
    }

    /**
     * 向后兼容构造器（忽略 baseDir 参数）。
     */
    public FileInteractStore(java.nio.file.Path baseDir) {
        this();
    }

    @Override
    public void create(InteractRequest req) {
        Storage.write(new String[]{"interact", req.getSessionID(), req.getRequestID()}, req);
    }

    @Override
    public boolean update(String requestID, String status, Map<String, Object> replyData, Long repliedAt) {
        String sessionID = findSessionByRequestID(requestID);
        if (sessionID == null) return false;
        try {
            InteractRequest req = Storage.read(
                    new String[]{"interact", sessionID, requestID}, InteractRequest.class);
            if (!"pending".equals(req.getStatus())) return false; // 幂等保护
            req.setStatus(status);
            if (replyData != null) req.setReplyData(replyData);
            if (repliedAt != null) req.setRepliedAt(repliedAt);
            Storage.write(new String[]{"interact", sessionID, requestID}, req);
            return true;
        } catch (Storage.NotFoundError e) {
            return false;
        }
    }

    @Override
    public InteractRequest get(String requestID) {
        String sessionID = findSessionByRequestID(requestID);
        if (sessionID == null) return null;
        try {
            return Storage.read(new String[]{"interact", sessionID, requestID}, InteractRequest.class);
        } catch (Storage.NotFoundError e) {
            return null;
        }
    }

    @Override
    public List<InteractRequest> listBySession(String sessionID) {
        List<InteractRequest> results = new ArrayList<>();
        for (String[] key : Storage.list(new String[]{"interact", sessionID})) {
            try {
                InteractRequest req = Storage.read(key, InteractRequest.class);
                if ("pending".equals(req.getStatus())) results.add(req);
            } catch (Storage.NotFoundError ignored) {}
        }
        return results;
    }

    @Override
    public List<InteractRequest> listPending() {
        List<InteractRequest> results = new ArrayList<>();
        for (String[] key : Storage.list(new String[]{"interact"})) {
            if (key.length >= 3) {
                try {
                    InteractRequest req = Storage.read(key, InteractRequest.class);
                    if ("pending".equals(req.getStatus())) results.add(req);
                } catch (Storage.NotFoundError ignored) {}
            }
        }
        return results;
    }

    @Override
    public void remove(String requestID) {
        String sessionID = findSessionByRequestID(requestID);
        if (sessionID == null) return;
        Storage.remove(new String[]{"interact", sessionID, requestID});
    }

    private String findSessionByRequestID(String requestID) {
        // 扫描所有 interact/ 目录查找对应的 requestID
        for (String[] key : Storage.list(new String[]{"interact"})) {
            if (key.length >= 3 && key[2].equals(requestID)) {
                return key[1]; // sessionID 是 key 的第二个组成部分
            }
        }
        return null;
    }
}