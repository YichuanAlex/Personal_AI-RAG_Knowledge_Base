package com.winning.ihs.agentrt.sess.share;

import com.winning.ihs.agentrt.base.model.Share;

// 分享外观类，从 Share 实体转换为展示层对象，对应 TS 侧的分享外观逻辑
public class ShareFacade {

    private String id; // 分享外观唯一标识
    private String sessionID; // 所属会话标识
    private String shareToken; // 分享令牌（用于访问分享内容）
    private long createdAt; // 创建时间戳
    private boolean isPublic = false; // 是否为公开分享

    // 从 Share 实体构建外观对象
    public static ShareFacade fromEntity(Share entity) {
        ShareFacade facade = new ShareFacade();
        facade.setId(entity.getId());
        facade.setSessionID(entity.getSessionId());
        facade.setCreatedAt(System.currentTimeMillis());
        return facade;
    }

    public ShareFacade() { }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getSessionID() { return sessionID; }
    public void setSessionID(String sessionID) { this.sessionID = sessionID; }
    public String getShareToken() { return shareToken; }
    public void setShareToken(String shareToken) { this.shareToken = shareToken; }
    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }
    public boolean isPublic() { return isPublic; }
    public void setPublic(boolean isPublic) { this.isPublic = isPublic; }
}
