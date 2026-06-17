package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.mapper.ShareMapper;
import com.winning.ihs.agentrt.base.model.Share;
import com.winning.ihs.agentrt.base.model.ShareSaved;
import com.winning.ihs.agentrt.core.project.Storage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;

/**
 * 分享管理服务 — 对齐 TS agent/share/Share.ts + ShareStore.ts。
 *
 * cluster 模式写入数据库；standalone 或 Mapper 未就绪时写入 Storage 文件。
 */
@Service
public class ShareService {

    public ShareService() { INSTANCE = this; }

    public static volatile ShareService INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(ShareService.class);

    private ShareMapper shareMapperOrNull() {
        MapperHolder holder = MapperHolder.INSTANCE;
        return holder == null ? null : holder.shareMapper;
    }

    private boolean useDiskStorage() {
        return Storage.isDisk() || shareMapperOrNull() == null;
    }

    private ShareMapper requireShareMapper() {
        ShareMapper mapper = shareMapperOrNull();
        if (mapper == null) {
            throw new IllegalStateException("Share database mapper is not available");
        }
        return mapper;
    }

    private static String[] shareKey(String id) {
        return new String[]{"share", id};
    }

    private static String[] savedKey(String userId, String id) {
        return new String[]{"share_saved", userId, id};
    }

    private void persistShare(Share share) {
        if (useDiskStorage()) {
            Storage.write(shareKey(share.getId()), share);
            return;
        }
        requireShareMapper().insert(share);
    }

    private Share loadShareById(String id) {
        if (useDiskStorage()) {
            try {
                return Storage.read(shareKey(id), Share.class);
            } catch (Storage.NotFoundError e) {
                return null;
            }
        }
        return requireShareMapper().getById(id);
    }

    private Share loadShareByCode(String code) {
        if (useDiskStorage()) {
            for (String[] key : Storage.list(new String[]{"share"})) {
                try {
                    Share share = Storage.read(key, Share.class);
                    if (share != null && code.equals(share.getShareCode())) return share;
                } catch (Storage.NotFoundError ignored) {}
            }
            return null;
        }
        return requireShareMapper().getByShareCode(code);
    }

    private void removeShare(String id) {
        if (useDiskStorage()) {
            Storage.remove(shareKey(id));
            return;
        }
        requireShareMapper().delete(id);
    }

    private void persistSaved(ShareSaved saved) {
        if (useDiskStorage()) {
            Storage.write(savedKey(saved.getUserId(), saved.getId()), saved);
            return;
        }
        requireShareMapper().insertSaved(saved);
    }

    private List<ShareSaved> loadSavedByUser(String userId) {
        String resolvedUserId = userId != null ? userId : "usr_default";
        if (useDiskStorage()) {
            List<ShareSaved> result = new ArrayList<>();
            for (String[] key : Storage.list(new String[]{"share_saved", resolvedUserId})) {
                try {
                    result.add(Storage.read(key, ShareSaved.class));
                } catch (Storage.NotFoundError ignored) {}
            }
            result.sort(Comparator.comparing(ShareSaved::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())));
            return result;
        }
        return requireShareMapper().listSavedByUser(resolvedUserId);
    }

    private void removeSaved(String savedId) {
        if (useDiskStorage()) {
            for (String[] key : Storage.list(new String[]{"share_saved"})) {
                if (key.length < 3 || !savedId.equals(key[2])) continue;
                try {
                    ShareSaved saved = Storage.read(key, ShareSaved.class);
                    if (saved != null && savedId.equals(saved.getId())) {
                        Storage.remove(key);
                        return;
                    }
                } catch (Storage.NotFoundError ignored) {}
            }
            return;
        }
        requireShareMapper().deleteSaved(savedId);
    }

    private void updateSavedTitleOnDisk(String savedId, String title) {
        for (String[] key : Storage.list(new String[]{"share_saved"})) {
            try {
                ShareSaved saved = Storage.read(key, ShareSaved.class);
                if (saved != null && savedId.equals(saved.getId())) {
                    saved.setTitle(title);
                    Storage.write(key, saved);
                    return;
                }
            } catch (Storage.NotFoundError ignored) {}
        }
    }

    public Share create(String sessionID, String userId, String messageId, Boolean allowContinueAsk) {
        Share share = new Share();
        share.setId("shr_" + UUID.randomUUID().toString().substring(0, 12));
        share.setShareCode(generateShareCode());
        share.setSecret(UUID.randomUUID().toString());
        share.setSessionId(sessionID);
        share.setUserId(userId != null && !userId.isBlank() ? userId : "usr_default");
        share.setMessageId(messageId);
        share.setAllowContinueAsk(allowContinueAsk != null ? allowContinueAsk : false);
        share.setCreatedAt(Instant.now());

        persistShare(share);
        log.info("Share created: id={}, code={}, disk={}", share.getId(), share.getShareCode(), useDiskStorage());
        return share;
    }

    public ShareSaved saveByCode(String code, String userId, String title) {
        Share share = loadShareByCode(code);
        if (share == null) {
            throw new IllegalArgumentException("Share code not found: " + code);
        }

        ShareSaved saved = new ShareSaved();
        saved.setId("sav_" + UUID.randomUUID().toString().substring(0, 12));
        saved.setUserId(userId != null && !userId.isBlank() ? userId : "usr_default");
        saved.setShareId(share.getId());
        saved.setCreatedAt(Instant.now());
        saved.setTitle(title != null ? title : "");

        persistSaved(saved);
        return saved;
    }

    public List<ShareSaved> listSaved(String userId) {
        return loadSavedByUser(userId);
    }

    public void updateSavedTitle(String savedId, String title) {
        if (useDiskStorage()) {
            updateSavedTitleOnDisk(savedId, title);
            return;
        }
        requireShareMapper().updateSavedTitle(savedId, title);
    }

    public void deleteSaved(String savedId) {
        removeSaved(savedId);
    }

    public Share getShare(String shareId) {
        return loadShareById(shareId);
    }

    public Share getByShareCode(String shareCode) {
        return loadShareByCode(shareCode);
    }

    public List<Share> listBySession(String sessionId) {
        if (useDiskStorage()) {
            List<Share> result = new ArrayList<>();
            for (String[] key : Storage.list(new String[]{"share"})) {
                try {
                    Share share = Storage.read(key, Share.class);
                    if (share != null && sessionId.equals(share.getSessionId())) result.add(share);
                } catch (Storage.NotFoundError ignored) {}
            }
            result.sort(Comparator.comparing(Share::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())));
            return result;
        }
        return requireShareMapper().listBySession(sessionId);
    }

    public List<Map<String, Object>> getShareData(String shareId, String userMessageID) {
        Share share = loadShareById(shareId);
        if (share == null) {
            throw new IllegalArgumentException("Share not found: " + shareId);
        }

        List<Map<String, Object>> exportData = new ArrayList<>();

        try {
            var session = SessionService.INSTANCE.getById(share.getSessionId());
            if (session != null) {
                exportData.add(Map.of("type", (Object) "session", "data", session));
            }
        } catch (Exception e) {
            log.warn("Failed to export session for share {}: {}", shareId, e.getMessage());
        }

        try {
            var messages = MessageService.INSTANCE.getMessagesFromDb(share.getSessionId());
            exportData.add(Map.of("type", (Object) "messages", "data", messages));
        } catch (Exception e) {
            log.warn("Failed to export messages for share {}: {}", shareId, e.getMessage());
        }

        return exportData;
    }

    public boolean deleteShare(String shareId, String secret) {
        Share share = loadShareById(shareId);
        if (share == null) return false;

        if (secret != null && !secret.equals(share.getSecret())) {
            throw new IllegalArgumentException("Invalid secret for share: " + shareId);
        }

        removeShare(shareId);
        log.info("Share deleted: {}", shareId);
        return true;
    }

    public Map<String, Object> syncShare(String shareId, String secret) {
        Share share = loadShareById(shareId);
        if (share == null) {
            throw new IllegalArgumentException("Share not found: " + shareId);
        }
        if (secret != null && !secret.equals(share.getSecret())) {
            throw new IllegalArgumentException("Invalid secret for share: " + shareId);
        }
        return Map.of("synced", true);
    }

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
