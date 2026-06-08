package com.winning.ihs.agentrt.sess.share;
import com.winning.ihs.agentrt.base.mapper.MapperHolder;

import com.winning.ihs.agentrt.base.model.Share;

import java.util.List;

/**
    * Share storage
    * persists share links:
    * - create, get, list, delete
    * Java adaptation: delegates to ShareMapper (MyBatis)
 */
// 分享存储类
public class ShareStore {

    /**
        * Get a share
     */
    // 根据 ID 获取分享记录，委托给 ShareMapper
    public Share get(String id) {
        return MapperHolder.INSTANCE.shareMapper.getById(id);
    }

    /**
        * Get shares by session
     */
    // 根据会话标识获取分享列表，委托给 ShareMapper
    public List<Share> getBySession(String sessionID) {
        return MapperHolder.INSTANCE.shareMapper.listBySession(sessionID);
    }

    /**
        * Create a share
     */
    // 创建分享记录，委托给 ShareMapper 插入并返回
    public Share create(Share share) {
        MapperHolder.INSTANCE.shareMapper.insert(share);
        return share;
    }

    /**
        * Delete a share
     */
    // 删除分享记录，委托给 ShareMapper
    public void delete(String id) {
        MapperHolder.INSTANCE.shareMapper.delete(id);
    }
}