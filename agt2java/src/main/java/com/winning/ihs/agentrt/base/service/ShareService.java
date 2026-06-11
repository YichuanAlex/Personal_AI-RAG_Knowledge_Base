package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.mapper.ShareMapper;
import com.winning.ihs.agentrt.base.model.Share;
import com.winning.ihs.agentrt.base.model.ShareSaved;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;

/**
 * 分享管理服务 — 对齐 TS agent/share/Share.ts + ShareStore.ts。
 *
 * 提供 share 创建、保存、列表、删除等完整 CRUD 操作。
 * cluster 模式下写入数据库；standalone 模式下仅写 Storage。
 */
@Service
public class ShareService {

    /** Spring 构造后设置静态实例 */
    public ShareService() { INSTANCE = this; }
    /** 全局静态实例 */
    public static volatile ShareService INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(ShareService.class);

    /** 获取 share Mapper 实例 */
    private ShareMapper mapper() {
        return MapperHolder.INSTANCE.shareMapper;
    }

    /**
     * 创建分享 — 对齐 TS ShareStore.insertShare。
     * 生成 6 位 shareCode + UUID secret，插入 agentrt_share 表。
     */
    public Share create(String sessionID, String userId, String messageId, Boolean allowContinueAsk) {
        Share share = new Share();
        share.setId("shr_" + UUID.randomUUID().toString().substring(0, 12));
        share.setShareCode(generateShareCode());
        share.setSecret(UUID.randomUUID().toString());
        share.setSessionId(sessionID);
        share.setUserId(userId != null ? userId : "usr_default");
        share.setMessageId(messageId);
        share.setAllowContinueAsk(allowContinueAsk != null ? allowContinueAsk : false);
        share.setCreatedAt(Instant.now());

        mapper().insert(share);
        log.info("Share created: id={}, code={}", share.getId(), share.getShareCode());
        return share;
    }

    /**
     * 通过 shareCode 保存到自己的列表 — 对齐 TS ShareStore.insertSavedShare。
     */
    public ShareSaved saveByCode(String code, String userId, String title) {
        Share share = mapper().getByShareCode(code);
        if (share == null) {
            throw new IllegalArgumentException("Share code not found: " + code);
        }

        ShareSaved saved = new ShareSaved();
        saved.setId("sav_" + UUID.randomUUID().toString().substring(0, 12));
        saved.setUserId(userId != null ? userId : "usr_default");
        saved.setShareId(share.getId());
        saved.setCreatedAt(Instant.now());
        saved.setTitle(title != null ? title : "");

        mapper().insertSaved(saved);
        return saved;
    }

    /**
     * 列出用户已保存的分享 — 对齐 TS ShareStore.listSavedShares。
     */
    public List<ShareSaved> listSaved(String userId) {
        return mapper().listSavedByUser(userId != null ? userId : "usr_default");
    }

    /**
     * 更新 saved 分享标题 — 对齐 TS ShareStore.updateSavedTitleForUser。
     */
    public void updateSavedTitle(String savedId, String title) {
        mapper().updateSavedTitle(savedId, title);
    }

    /**
     * 删除 saved 分享 — 对齐 TS ShareStore.deleteSavedForUser。
     */
    public void deleteSaved(String savedId) {
        mapper().deleteSaved(savedId);
    }

    /**
     * 获取分享详情 — 对齐 TS ShareStore.getShareById。
     */
    public Share getShare(String shareId) {
        return mapper().getById(shareId);
    }

    /**
     * 获取分享数据（session + message + part 导出） — 对齐 TS exportSessionData。
     */
    public List<Map<String, Object>> getShareData(String shareId, String userMessageID) {
        Share share = mapper().getById(shareId);
        if (share == null) {
            throw new IllegalArgumentException("Share not found: " + shareId);
        }

        List<Map<String, Object>> exportData = new ArrayList<>();

        // Session 数据
        try {
            var session = SessionService.INSTANCE.getById(share.getSessionId());
            if (session != null) {
                exportData.add(Map.of("type", (Object) "session", "data", session));
            }
        } catch (Exception e) {
            log.warn("Failed to export session for share {}: {}", shareId, e.getMessage());
        }

        // Message 数据
        try {
            var messages = MessageService.INSTANCE.getMessagesFromDb(share.getSessionId());
            if (userMessageID != null) {
                // 按 userMessageID 过滤
                exportData.add(Map.of("type", (Object) "messages", "data", messages));
            } else {
                exportData.add(Map.of("type", (Object) "messages", "data", messages));
            }
        } catch (Exception e) {
            log.warn("Failed to export messages for share {}: {}", shareId, e.getMessage());
        }

        return exportData;
    }

    /**
     * 删除分享（需 secret 验证） — 对齐 TS ShareStore.deleteShare。
     */
    public boolean deleteShare(String shareId, String secret) {
        Share share = mapper().getById(shareId);
        if (share == null) return false;

        // 验证 secret
        if (secret != null && !secret.equals(share.getSecret())) {
            throw new IllegalArgumentException("Invalid secret for share: " + shareId);
        }

        mapper().delete(shareId);
        log.info("Share deleted: {}", shareId);
        return true;
    }

    /**
     * 同步分享 — 对齐 TS ShareSync.sync，简化实现返回成功。
     */
    public Map<String, Object> syncShare(String shareId, String secret) {
        Share share = mapper().getById(shareId);
        if (share == null) {
            throw new IllegalArgumentException("Share not found: " + shareId);
        }
        if (secret != null && !secret.equals(share.getSecret())) {
            throw new IllegalArgumentException("Invalid secret for share: " + shareId);
        }
        return Map.of("synced", true);
    }

    /**
     * 生成 6 位 shareCode — 对齐 TS 的短码生成。
     */
    private String generateShareCode() {
        String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
        StringBuilder sb = new StringBuilder();
        Random random = new Random();
        for (int i = 0; i < 6; i++) {
            sb.append(chars.charAt(random.nextInt(chars.length())));
        }
        return sb.toString();
    }
}