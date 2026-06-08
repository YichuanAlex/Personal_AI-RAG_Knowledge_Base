package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.model.Share;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
    * Session 分享服务 — 管理 session 的 share 链接 CRUD
 */
@Service
public class SessionShareService {

    /** Spring 构造后设置静态实例 */
    public SessionShareService() { INSTANCE = this; }
    /** 全局静态实例 */
    public static volatile SessionShareService INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(SessionShareService.class);

    /** 创建分享链接 */
    public Share createShare(String sessionId, String userId, String messageId, boolean allowContinueAsk) {
        Share share = new Share();
        share.setId(UUID.randomUUID().toString());
        share.setShareCode(UUID.randomUUID().toString().substring(0, 8));
        share.setSecret(UUID.randomUUID().toString().substring(0, 16));
        share.setSessionId(sessionId);
        share.setUserId(userId);
        share.setMessageId(messageId);
        share.setAllowContinueAsk(allowContinueAsk);
        share.setCreatedAt(java.time.Instant.now());
        MapperHolder.INSTANCE.shareMapper.insert(share);
        log.info("Share created for session {}: {}", sessionId, share.getShareCode());
        return share;
    }

    /** 删除分享 */
    public void deleteShare(String shareId) {
        MapperHolder.INSTANCE.shareMapper.delete(shareId);
    }

    /** 通过分享码获取分享 */
    public Share getShareByCode(String shareCode) {
        return MapperHolder.INSTANCE.shareMapper.getByShareCode(shareCode);
    }

    /** 列出 session 的所有分享 */
    public List<Share> listSharesBySession(String sessionId) {
        return MapperHolder.INSTANCE.shareMapper.listBySession(sessionId);
    }
}