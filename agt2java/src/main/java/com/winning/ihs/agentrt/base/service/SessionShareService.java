package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.base.model.Share;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Session 分享服务 — 委托 ShareService，统一 standalone / cluster 存储逻辑。
 */
@Service
public class SessionShareService {

    public SessionShareService() { INSTANCE = this; }

    public static volatile SessionShareService INSTANCE;

    public Share createShare(String sessionId, String userId, String messageId, boolean allowContinueAsk) {
        return ShareService.INSTANCE.create(sessionId, userId, messageId, allowContinueAsk);
    }

    public void deleteShare(String shareId) {
        ShareService.INSTANCE.deleteShare(shareId, null);
    }

    public Share getShareByCode(String shareCode) {
        return ShareService.INSTANCE.getByShareCode(shareCode);
    }

    public List<Share> listSharesBySession(String sessionId) {
        return ShareService.INSTANCE.listBySession(sessionId);
    }
}
