package com.winning.ihs.agentrt.base.mapper;

import com.winning.ihs.agentrt.base.model.Share;
import com.winning.ihs.agentrt.base.model.ShareSaved;
import org.apache.ibatis.annotations.*;
import java.util.List;

/**
    * 分享 Mapper — agentrt_share 和 agentrt_share_saved 表的 CRUD 操作
 */
@Mapper
public interface ShareMapper {

    /** 静态实例引用，供非 Spring 管理类访问 */
    public static ShareMapper INSTANCE = null;

    /** 按 ID 查询分享 */
    @Select("SELECT * FROM agentrt_share WHERE id = #{id}")
    Share getById(@Param("id") String id);

    /** 通过 shareCode 查询分享 */
    @Select("SELECT * FROM agentrt_share WHERE share_code = #{shareCode}")
    Share getByShareCode(@Param("shareCode") String shareCode);

    /** 查询指定 session 的所有分享 */
    @Select("SELECT * FROM agentrt_share WHERE session_id = #{sessionId}")
    List<Share> listBySession(@Param("sessionId") String sessionId);

    /** 查询指定用户的所有分享 */
    @Select("SELECT * FROM agentrt_share WHERE user_id = #{userId}")
    List<Share> listByUser(@Param("userId") String userId);

    /** 插入新分享记录 */
    @Insert("INSERT INTO agentrt_share (id, share_code, secret, session_id, user_id, message_id, allow_continue_ask, created_at) " +
            "VALUES (#{id}, #{shareCode}, #{secret}, #{sessionId}, #{userId}, #{messageId}, #{allowContinueAsk}, #{createdAt})")
    void insert(Share share);

    /** 删除指定分享 */
    @Delete("DELETE FROM agentrt_share WHERE id = #{id}")
    void delete(@Param("id") String id);

    /** 查询用户已保存的分享列表 */
    @Select("SELECT * FROM agentrt_share_saved WHERE user_id = #{userId}")
    List<ShareSaved> listSavedByUser(@Param("userId") String userId);

    /** 保存分享到用户列表（冲突时忽略） */
    @Insert("INSERT INTO agentrt_share_saved (id, user_id, share_id, created_at, title) " +
            "VALUES (#{id}, #{userId}, #{shareId}, #{createdAt}, #{title}) " +
            "ON CONFLICT (user_id, share_id) DO NOTHING")
    void insertSaved(ShareSaved shareSaved);

    /** 删除已保存的分享 */
    @Delete("DELETE FROM agentrt_share_saved WHERE id = #{id}")
    void deleteSaved(@Param("id") String id);

    /** 按 ID 查询已保存的分享 */
    @Select("SELECT * FROM agentrt_share_saved WHERE id = #{id}")
    ShareSaved getSavedById(@Param("id") String id);

    /** 更新已保存分享的标题 */
    @Update("UPDATE agentrt_share_saved SET title = #{title} WHERE id = #{id}")
    void updateSavedTitle(@Param("id") String id, @Param("title") String title);

    /** 按 shareId 查询已保存的分享 */
    @Select("SELECT * FROM agentrt_share_saved WHERE share_id = #{shareId}")
    ShareSaved getSavedByShareId(@Param("shareId") String shareId);
}