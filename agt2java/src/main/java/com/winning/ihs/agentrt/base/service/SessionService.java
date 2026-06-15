package com.winning.ihs.agentrt.base.service;
import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.store.SessionRowMapper;
import com.winning.ihs.agentrt.chat.compact.CompactService;
import com.winning.ihs.agentrt.chat.loop.CompactBridge;
import com.winning.ihs.agentrt.core.project.Storage;
import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.base.model.Share;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.List;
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
    /** 生成 session ID：ses_ 前缀 + UUID 去连字符截取 26 位，总计 30 字符 */
    private static String generateSessionId() {
        return "ses_" + UUID.randomUUID().toString().replace("-", "").substring(0, 26);
    }
    /** 创建新 session */
    public Session create(String userId, String projectId, String directory, String title) {
        ProjectService.INSTANCE.ensureProject(projectId, directory);
        long now = System.currentTimeMillis();
        Session session = new Session();
        session.setId(generateSessionId());
        session.setUserId(userId);
        session.setProjectId(projectId);
        session.setDirectory(directory);
        session.setTitle(title != null ? title : "New Session");
        session.setStatus(1);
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
    /** 按用户和状态列出 session */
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
    /** 按目录和状态列出 session */
    public List<Session> listByDirectory(String directory, int status) {
        if (Storage.isDisk()) {
            List<Session> result = new java.util.ArrayList<>();
            for (String[] key : Storage.list(new String[]{"session"})) {
                try {
                    Session s = Storage.read(key, Session.class);
                    if (s != null && directory.equals(s.getDirectory()) && s.getStatus() == status) {
                        result.add(s);
                    }
                } catch (Storage.NotFoundError ignored) {}
            }
            result.sort((a, b) -> Long.compare(b.getUpdatedAt(), a.getUpdatedAt()));
            return result;
        }
        return hydrateSessions(MapperHolder.INSTANCE.sessionMapper.listByDirectory(directory, status));
    }
    /** 刷新会话最后活动时间（消息写入后调用） */
    public void touchUpdatedAt(String id) {
        if (Storage.isDisk()) {
            Session session = getById(id);
            if (session == null) {
                return;
            }
            session.setUpdatedAt(System.currentTimeMillis());
            Storage.write(new String[]{"session", session.getProjectId(), id}, session);
            return;
        }
        Session session = MapperHolder.INSTANCE.sessionMapper.getById(id);
        if (session == null) {
            return;
        }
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

    /** 更新 session（标题和归档状态） */
    public Session update(String id, String title, Boolean archived) {
        Session session = MapperHolder.INSTANCE.sessionMapper.getById(id);
        if (session == null) throw new IllegalArgumentException("Session not found: " + id);
        if (title != null) session.setTitle(title);
        if (archived != null) session.setStatus(archived ? 0 : 1);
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