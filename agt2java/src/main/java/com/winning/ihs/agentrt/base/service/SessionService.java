package com.winning.ihs.agentrt.base.service;
import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.store.SessionRowMapper;
import com.winning.ihs.agentrt.chat.compact.CompactService;
import com.winning.ihs.agentrt.chat.loop.CompactBridge;
import com.winning.ihs.agentrt.core.project.Storage;
import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.base.model.Share;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthService;
import com.winning.ihs.agentrt.sess.state.SessionStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
/**
 * Session 服务 — 管理 session 的创建、查询、更新、删除、fork 和分享。
 * 支持 standalone（文件存储）和 cluster（数据库）两种模式。
 */
@Service
public class SessionService {
    /** 全局静态实例 */
    public static volatile SessionService INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(SessionService.class);
    private final SessionShareService shareService; // 分享服务
    /** 构造方法：注入分享服务 */
    public SessionService(SessionShareService shareService) {
        this.shareService = shareService;
        INSTANCE = this;
    }

    /**
     * 数据迁移 — 将旧语义的 status 值转换为新语义（幂等，仅执行一次）。
     * 旧：0=归档, 1=未归档 → 新：0=IDLE(空闲), 1=ACTIVE(忙碌), 5=ARCHIVED(归档)
     *
     * <p>幂等保证：通过 {@code agentrt_migration_log} 表记录迁移状态，
     * 只有标记不存在时才执行迁移，执行完毕后写入标记。</p>
     */
    @jakarta.annotation.PostConstruct
    void migrateStatus() {
        migrateStatusSemanticsV2();
        repairFalseArchivedSessions();
    }

    /**
     * 旧布尔语义 → 新枚举语义（仅 1→0）。
     * 勿将 status=0 写成 ARCHIVED(5)：新代码早已用 0 表示 IDLE，与旧「0=归档」不可区分。
     */
    private void migrateStatusSemanticsV2() {
        final String MIGRATION_NAME = "status_semantics_v2";

        if (Storage.isDisk()) {
            String[] markerKey = new String[]{"migration", "status_semantics_v2"};
            try {
                String marker = Storage.read(markerKey, String.class);
                if (marker != null) {
                    log.debug("Session status migration (disk) already applied, skipping");
                    return;
                }
            } catch (Storage.NotFoundError ignored) {
                // 标记不存在 → 需要执行迁移
            }

            int migrated = 0;
            for (String[] key : Storage.list(new String[]{"session"})) {
                try {
                    Session s = Storage.read(key, Session.class);
                    if (s != null) {
                        int oldStatus = s.getStatus();
                        int newStatus = migrateStatusValue(oldStatus);
                        if (oldStatus != newStatus) {
                            s.setStatus(newStatus);
                            Storage.write(key, s);
                            migrated++;
                        }
                    }
                } catch (Storage.NotFoundError ignored) {}
            }
            Storage.write(markerKey, "applied");
            if (migrated > 0) log.info("Session status migration (disk): {} records updated (1→IDLE)", migrated);
            else log.info("Session status migration (disk): no records needed migration, marker recorded");
            return;
        }
        if (MapperHolder.INSTANCE != null && MapperHolder.INSTANCE.sessionMapper != null
                && MapperHolder.INSTANCE.migrationMapper != null) {
            try {
                MapperHolder.INSTANCE.migrationMapper.ensureTable();
                int count = MapperHolder.INSTANCE.migrationMapper.countByName(MIGRATION_NAME);
                if (count > 0) {
                    log.debug("Session status migration (db) already applied, skipping");
                    return;
                }
                int active = MapperHolder.INSTANCE.sessionMapper.migrateStatus(1, SessionStatus.IDLE.getCode());
                String now = String.valueOf(System.currentTimeMillis());
                MapperHolder.INSTANCE.migrationMapper.insert(MIGRATION_NAME, now);
                if (active > 0) {
                    log.info("Session status migration (db): {} active(1→0)", active);
                } else {
                    log.info("Session status migration (db): no records needed migration, marker recorded");
                }
            } catch (Exception e) {
                log.warn("Session status migration skipped (table may not exist yet): {}", e.getMessage());
            }
        }
    }

    /**
     * 修复误迁移：曾将新语义 IDLE(0) 批量写成 ARCHIVED(5)，导致侧边栏列表为空。
     */
    private void repairFalseArchivedSessions() {
        final String REPAIR_NAME = "status_semantics_v2_repair";

        if (Storage.isDisk()) {
            String[] markerKey = new String[]{"migration", REPAIR_NAME};
            try {
                if (Storage.read(markerKey, String.class) != null) {
                    return;
                }
            } catch (Storage.NotFoundError ignored) {
            }

            int repaired = 0;
            for (String[] key : Storage.list(new String[]{"session"})) {
                try {
                    Session s = Storage.read(key, Session.class);
                    if (s != null && s.getStatus() == SessionStatus.ARCHIVED.getCode()) {
                        s.setStatus(SessionStatus.IDLE.getCode());
                        Storage.write(key, s);
                        repaired++;
                    }
                } catch (Storage.NotFoundError ignored) {}
            }
            Storage.write(markerKey, "applied");
            if (repaired > 0) {
                log.info("Session status repair (disk): {} false-archived sessions restored to IDLE", repaired);
            }
            return;
        }
        if (MapperHolder.INSTANCE != null && MapperHolder.INSTANCE.sessionMapper != null
                && MapperHolder.INSTANCE.migrationMapper != null) {
            try {
                MapperHolder.INSTANCE.migrationMapper.ensureTable();
                if (MapperHolder.INSTANCE.migrationMapper.countByName(REPAIR_NAME) > 0) {
                    return;
                }
                int repaired = MapperHolder.INSTANCE.sessionMapper.migrateStatus(
                        SessionStatus.ARCHIVED.getCode(), SessionStatus.IDLE.getCode());
                MapperHolder.INSTANCE.migrationMapper.insert(REPAIR_NAME, String.valueOf(System.currentTimeMillis()));
                if (repaired > 0) {
                    log.info("Session status repair (db): {} false-archived sessions restored to IDLE", repaired);
                }
            } catch (Exception e) {
                log.warn("Session status repair skipped: {}", e.getMessage());
            }
        }
    }

    /** 迁移单个 status 值：旧 1→0(IDLE)；0 保持 IDLE，其他值不变 */
    private static int migrateStatusValue(int oldStatus) {
        if (oldStatus == 1) return SessionStatus.IDLE.getCode();
        return oldStatus;
    }

    /** 生成 session ID：ses_ 前缀 + UUID 去连字符截取 26 位，总计 30 字符 */
    private static String generateSessionId() {
        return "ses_" + UUID.randomUUID().toString().replace("-", "").substring(0, 26);
    }
    /** 创建新 session — 状态为 IDLE（空闲） */
    public Session create(String userId, String projectId, String directory, String title) {
        ProjectService.INSTANCE.ensureProject(projectId, directory);
        long now = System.currentTimeMillis();
        Session session = new Session();
        session.setId(generateSessionId());
        session.setUserId(userId);
        session.setProjectId(projectId);
        session.setDirectory(directory);
        session.setTitle(title != null ? title : "New Session");
        session.setStatus(SessionStatus.IDLE.getCode()); // 新建会话初始为空闲
        session.setCreatedAt(now);
        session.setUpdatedAt(now);
        if (Storage.isDisk()) {
            Storage.write(new String[]{"session", projectId, session.getId()}, session);
        } else {
            session.setData(SessionRowMapper.sessionToDataJson(session));
            MapperHolder.INSTANCE.sessionMapper.insert(session);
            if (Storage.shouldWriteSessionToDisk()) {
                Storage.write(new String[]{"session", projectId, session.getId()}, session);
            }
        }
        log.info("Session created: {}", session.getId());
        return session;
    }
    /** 按 ID 获取 session */
    public Session getById(String id) {
        if (Storage.isDisk()) {
            for (String[] key : Storage.list(new String[]{"session"})) {
                if (key.length >= 3 && key[2].equals(id)) {
                    try { return Storage.read(key, Session.class); } catch (Storage.NotFoundError ignored) {}
                }
            }
            return null;
        }
        return hydrateSession(MapperHolder.INSTANCE.sessionMapper.getById(id));
    }

    /** 查询单个会话状态 — 返回 SessionStatus 枚举，sessionID 不存在时返回 null */
    public SessionStatus getStatus(String id) {
        Session session = getById(id);
        if (session == null) return null;
        return SessionStatus.fromCode(session.getStatus());
    }

    /**
     * 批量查询多个会话状态 — 一条 SQL / 一次 Disk 扫描，避免循环查库。
     * 返回 sessionID → SessionStatus 的映射；不存在的 sessionID 不会出现在结果中。
     */
    public Map<String, SessionStatus> getStatuses(List<String> ids) {
        if (ids == null || ids.isEmpty()) return Map.of();
        Map<String, SessionStatus> result = new LinkedHashMap<>();
        if (Storage.isDisk()) {
            // Disk 模式：一次性扫描所有 session 文件，按 ID 集合过滤
            Set<String> idSet = new HashSet<>(ids);
            for (String[] key : Storage.list(new String[]{"session"})) {
                try {
                    Session s = Storage.read(key, Session.class);
                    if (s != null && idSet.contains(s.getId())) {
                        result.put(s.getId(), SessionStatus.fromCode(s.getStatus()));
                    }
                } catch (Storage.NotFoundError ignored) {}
            }
            return result;
        }
        // DB 模式：一条 IN 查询
        List<Session> sessions = MapperHolder.INSTANCE.sessionMapper.listByIds(ids);
        for (Session s : sessions) {
            result.put(s.getId(), SessionStatus.fromCode(s.getStatus()));
        }
        return result;
    }

    /**
     * 列出非归档会话 — 排除 status=ARCHIVED(5) 的记录。
     * 不再按 exact status 筛选，改为排除归档。
     */
    public List<Session> listActive(String userId) {
        if (Storage.isDisk()) {
            List<Session> result = new java.util.ArrayList<>();
            for (String[] key : Storage.list(new String[]{"session"})) {
                try {
                    Session s = Storage.read(key, Session.class);
                    if (s != null && userId.equals(s.getUserId())
                            && s.getStatus() != SessionStatus.ARCHIVED.getCode()) {
                        result.add(s);
                    }
                } catch (Storage.NotFoundError ignored) {}
            }
            result.sort((a, b) -> Long.compare(b.getUpdatedAt(), a.getUpdatedAt()));
            return result;
        }
        return hydrateSessions(MapperHolder.INSTANCE.sessionMapper.listActive(userId));
    }

    /** 按用户和指定状态列出 session（精确匹配） */
    public List<Session> listByUser(String userId, int status) {
        if (Storage.isDisk()) {
            List<Session> result = new java.util.ArrayList<>();
            for (String[] key : Storage.list(new String[]{"session"})) {
                try {
                    Session s = Storage.read(key, Session.class);
                    if (s != null && userId.equals(s.getUserId()) && s.getStatus() == status) {
                        result.add(s);
                    }
                } catch (Storage.NotFoundError ignored) {}
            }
            result.sort((a, b) -> Long.compare(b.getUpdatedAt(), a.getUpdatedAt()));
            return result;
        }
        return hydrateSessions(MapperHolder.INSTANCE.sessionMapper.listByUser(userId, status));
    }
    /** 按项目和目录列出 session */
    public List<Session> listByProject(String projectId, String directory) {
        if (Storage.isDisk()) {
            List<Session> result = new java.util.ArrayList<>();
            for (String[] key : Storage.list(new String[]{"session"})) {
                try {
                    Session s = Storage.read(key, Session.class);
                    if (s != null && projectId.equals(s.getProjectId()) && (directory == null || directory.equals(s.getDirectory()))) {
                        result.add(s);
                    }
                } catch (Storage.NotFoundError ignored) {}
            }
            result.sort((a, b) -> Long.compare(b.getUpdatedAt(), a.getUpdatedAt()));
            return result;
        }
        return hydrateSessions(MapperHolder.INSTANCE.sessionMapper.listByProject(projectId, directory));
    }
    /** 按目录列出非归档会话 */
    public List<Session> listActiveByDirectory(String directory) {
        if (Storage.isDisk()) {
            List<Session> result = new java.util.ArrayList<>();
            for (String[] key : Storage.list(new String[]{"session"})) {
                try {
                    Session s = Storage.read(key, Session.class);
                    if (s != null && directory.equals(s.getDirectory())
                            && s.getStatus() != SessionStatus.ARCHIVED.getCode()) {
                        result.add(s);
                    }
                } catch (Storage.NotFoundError ignored) {}
            }
            result.sort((a, b) -> Long.compare(b.getUpdatedAt(), a.getUpdatedAt()));
            return result;
        }
        return hydrateSessions(MapperHolder.INSTANCE.sessionMapper.listActiveByDirectory(directory));
    }

    /** 列出最近的非归档会话（用于最近活跃会话列表） */
    public List<Session> listRecent(long cutoffTime, int maxResults) {
        if (Storage.isDisk()) {
            List<Session> result = new java.util.ArrayList<>();
            for (String[] key : Storage.list(new String[]{"session"})) {
                try {
                    Session s = Storage.read(key, Session.class);
                    if (s != null && s.getUpdatedAt() >= cutoffTime
                            && s.getStatus() != SessionStatus.ARCHIVED.getCode()) {
                        result.add(s);
                    }
                } catch (Storage.NotFoundError ignored) {}
            }
            result.sort((a, b) -> Long.compare(b.getUpdatedAt(), a.getUpdatedAt()));
            if (result.size() > maxResults) result = result.subList(0, maxResults);
            return result;
        }
        return hydrateSessions(MapperHolder.INSTANCE.sessionMapper.listRecent(cutoffTime, maxResults));
    }

    /** 刷新会话最后活动时间（消息写入后调用） */
    public void touchUpdatedAt(String id) {
        if (Storage.isDisk()) {
            Session session = getById(id);
            if (session == null) return;
            session.setUpdatedAt(System.currentTimeMillis());
            Storage.write(new String[]{"session", session.getProjectId(), id}, session);
            return;
        }
        Session session = MapperHolder.INSTANCE.sessionMapper.getById(id);
        if (session == null) return;
        session.setUpdatedAt(System.currentTimeMillis());
        session.setData(SessionRowMapper.sessionToDataJson(session));
        MapperHolder.INSTANCE.sessionMapper.update(session);
        if (Storage.shouldWriteSessionToDisk()) {
            Storage.write(new String[]{"session", session.getProjectId(), id}, session);
        }
    }

    /** 仅更新 session.data JSON（供 DbSessionPreference 等外部写入扩展字段） */
    public void updateData(Session session) {
        if (session == null || session.getId() == null) return;
        if (Storage.isDisk()) {
            Storage.write(new String[]{"session", session.getProjectId(), session.getId()}, session);
            return;
        }
        session.setData(SessionRowMapper.sessionToDataJson(session));
        MapperHolder.INSTANCE.sessionMapper.update(session);
        if (Storage.shouldWriteSessionToDisk()) {
            Storage.write(new String[]{"session", session.getProjectId(), session.getId()}, session);
        }
    }

    /**
     * 更新会话运行时状态（IDLE/ACTIVE） — 由 SessionStateTracker 调用。
     * 仅更新 status 和 updatedAt，不修改 title/data。
     */
    public void updateStatus(String id, int status) {
        if (Storage.isDisk()) {
            Session session = getById(id);
            if (session == null) return;
            session.setStatus(status);
            session.setUpdatedAt(System.currentTimeMillis());
            Storage.write(new String[]{"session", session.getProjectId(), id}, session);
            return;
        }
        Session session = MapperHolder.INSTANCE.sessionMapper.getById(id);
        if (session == null) return;
        session.setStatus(status);
        session.setUpdatedAt(System.currentTimeMillis());
        session.setData(SessionRowMapper.sessionToDataJson(session));
        MapperHolder.INSTANCE.sessionMapper.update(session);
        if (Storage.shouldWriteSessionToDisk()) {
            Storage.write(new String[]{"session", session.getProjectId(), id}, session);
        }
    }

    /** 更新 session（标题和归档状态） */
    public Session update(String id, String title, Boolean archived) {
        Session session;
        if (Storage.isDisk()) {
            session = getById(id);
        } else {
            session = MapperHolder.INSTANCE.sessionMapper.getById(id);
        }
        if (session == null) throw new IllegalArgumentException("Session not found: " + id);
        if (title != null) session.setTitle(title);
        if (archived != null) session.setStatus(archived ? SessionStatus.ARCHIVED.getCode() : SessionStatus.IDLE.getCode());
        session.setUpdatedAt(System.currentTimeMillis());
        if (Storage.isDisk()) {
            Storage.write(new String[]{"session", session.getProjectId(), id}, session);
        } else {
            session.setData(SessionRowMapper.sessionToDataJson(session));
            MapperHolder.INSTANCE.sessionMapper.update(session);
            if (Storage.shouldWriteSessionToDisk()) {
                Storage.write(new String[]{"session", session.getProjectId(), id}, session);
            }
        }
        return session;
    }
    /** 删除 session 及其所有消息 + 压缩上下文 */
    public void delete(String id) {
        Session session = getById(id);
        String projectId = session != null ? session.getProjectId() : "default";
        // 清理压缩上下文（内存缓存 + DB）和熔断器
        CompactService.INSTANCE.clear(id);
        CompactBridge.INSTANCE.removeSession(id);
        if (Storage.isDisk()) {
            for (String[] msgKey : Storage.list(new String[]{"message", id})) {
                String msgId = msgKey[msgKey.length - 1];
                for (String[] partKey : Storage.list(new String[]{"part", msgId})) {
                    Storage.remove(partKey);
                }
                Storage.remove(msgKey);
            }
            Storage.remove(new String[]{"session", projectId, id});
            Storage.remove(new String[]{"todo", id});
        } else {
            if (Storage.shouldWriteSessionToDisk()) {
                for (String[] msgKey : Storage.list(new String[]{"message", id})) {
                    String msgId = msgKey[msgKey.length - 1];
                    for (String[] partKey : Storage.list(new String[]{"part", msgId})) {
                        Storage.remove(partKey);
                    }
                    Storage.remove(msgKey);
                }
                Storage.remove(new String[]{"session", projectId, id});
                Storage.remove(new String[]{"todo", id});
            }
            MessageService.INSTANCE.deleteMessagesBySession(id);
            MapperHolder.INSTANCE.sessionMapper.delete(id);
        }
        log.info("Session deleted (including messages): {}", id);
        if (SessionRestAuthService.INSTANCE != null) {
            SessionRestAuthService.INSTANCE.evict(id);
        }
    }
    /** 为 session 创建分享链接 */
    public Share createShare(String sessionId, String userId, String messageId, boolean allowContinueAsk) {
        return shareService.createShare(sessionId, userId, messageId, allowContinueAsk);
    }
    /** 删除分享链接 */
    public void deleteShare(String shareId) { shareService.deleteShare(shareId); }
    /** 通过分享码获取分享 */
    public Share getShareByCode(String shareCode) { return shareService.getShareByCode(shareCode); }
    /** 列出 session 的所有分享 */
    public List<Share> listSharesBySession(String sessionId) { return shareService.listSharesBySession(sessionId); }
    /** Fork（分支）session，创建子 session */
    public Session fork(String sourceSessionId, String userId, String upToMessageId) {
        Session source = getById(sourceSessionId);
        if (source == null) throw new IllegalArgumentException("Session not found: " + sourceSessionId);
        Session forked = create(userId, source.getProjectId(), source.getDirectory(),
                source.getTitle() + " (fork)");
        forked.setParentId(sourceSessionId);
        if (Storage.isDisk()) {
            Storage.write(new String[]{"session", forked.getProjectId(), forked.getId()}, forked);
        } else {
            forked.setData(SessionRowMapper.sessionToDataJson(forked));
            MapperHolder.INSTANCE.sessionMapper.update(forked);
        }
        log.info("Session forked: {} -> {}", sourceSessionId, forked.getId());
        return forked;
    }
    /** 获取 fork 出的子 session 列表 */
    public List<Session> getChildren(String parentSessionId) {
        if (Storage.isDisk()) {
            List<Session> result = new java.util.ArrayList<>();
            for (String[] key : Storage.list(new String[]{"session"})) {
                try {
                    Session s = Storage.read(key, Session.class);
                    if (s != null && parentSessionId.equals(s.getParentId())) {
                        result.add(s);
                    }
                } catch (Storage.NotFoundError ignored) {}
            }
            return result;
        }
        return hydrateSessions(MapperHolder.INSTANCE.sessionMapper.listByParent(parentSessionId));
    }

    private static Session hydrateSession(Session session) {
        if (session != null) {
            SessionRowMapper.applySessionData(session, session.getData());
        }
        return session;
    }

    private static List<Session> hydrateSessions(List<Session> sessions) {
        if (sessions == null || sessions.isEmpty()) {
            return sessions;
        }
        for (Session s : sessions) {
            hydrateSession(s);
        }
        return sessions;
    }
}
