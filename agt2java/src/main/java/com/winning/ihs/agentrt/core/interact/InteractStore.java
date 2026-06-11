package com.winning.ihs.agentrt.core.interact;

import java.util.List;
import java.util.Map;

/**
 * 交互请求持久化存储接口。
 * 对应 TS InteractStore.ts 1:1。
 */
public interface InteractStore {
    void create(InteractRequest req);
    boolean update(String requestID, String status, Map<String, Object> replyData, Long repliedAt);
    InteractRequest get(String requestID);
    List<InteractRequest> listBySession(String sessionID);
    List<InteractRequest> listPending();
    void remove(String requestID);
}