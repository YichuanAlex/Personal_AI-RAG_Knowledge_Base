package com.winning.ihs.agentrt.sess.share;
import com.winning.ihs.agentrt.base.mapper.MapperHolder;

import com.winning.ihs.agentrt.base.model.Share;

import java.util.List;

/**
 * Share storage — mirrors TS share/ShareStore.ts 1:1.
 *
 * TS ShareStore persists share links:
 * - create, get, list, delete
 *
 * Java adaptation: delegates to ShareMapper (MyBatis).
 */
// 分享存储类，对应 TS 侧的 share/ShareStore.ts，Java 侧委托给 ShareMapper (MyBatis) 进行持久化操作
public class ShareStore {


    /**
     * Get a share — mirrors TS ShareStore.get().
     */
    // 根据 ID 获取分享记录，委托给 ShareMapper
    public Share get(String id) {
        return MapperHolder.INSTANCE.shareMapper.getById(id);
    }

    /**
     * Get shares by session — mirrors TS ShareStore.getBySession().
     */
    // 根据会话标识获取分享列表，委托给 ShareMapper
    public List<Share> getBySession(String sessionID) {
        return MapperHolder.INSTANCE.shareMapper.listBySession(sessionID);
    }

    /**
     * Create a share — mirrors TS ShareStore.create().
     */
    // 创建分享记录，委托给 ShareMapper 插入并返回
    public Share create(Share share) {
        MapperHolder.INSTANCE.shareMapper.insert(share);
        return share;
    }

    /**
     * Delete a share — mirrors TS ShareStore.delete().
     */
    // 删除分享记录，委托给 ShareMapper
    public void delete(String id) {
        MapperHolder.INSTANCE.shareMapper.delete(id);
    }
}