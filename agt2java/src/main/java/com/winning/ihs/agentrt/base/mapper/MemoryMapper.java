package com.winning.ihs.agentrt.base.mapper;

import com.winning.ihs.agentrt.base.model.Memory;
import org.apache.ibatis.annotations.*;
import java.util.List;

/**
 * 记忆数据 Mapper — agentrt_memory 表的 CRUD 操作。
 */
@Mapper
public interface MemoryMapper {

    String CHAR19 = "com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler";

    /** 静态实例引用，供非 Spring 管理类访问 */
    MemoryMapper INSTANCE = null;

    /** 按目录、用户和路径查询记忆条目 */
    @Select("SELECT * FROM agentrt_memory WHERE directory = #{directory} AND user_id = #{userId} AND path = #{path}")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    Memory getByPath(@Param("directory") String directory, @Param("userId") String userId, @Param("path") String path);

    /** 按目录和用户列出记忆条目（不含 content） */
    @Select("SELECT id, directory, user_id, path, content_hash, created_at, updated_at FROM agentrt_memory WHERE directory = #{directory} AND user_id = #{userId}")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    List<Memory> listByDirectory(@Param("directory") String directory, @Param("userId") String userId);

    /** 按目录和用户列出所有记忆路径 */
    @Select("SELECT path FROM agentrt_memory WHERE directory = #{directory} AND user_id = #{userId}")
    List<String> listPaths(@Param("directory") String directory, @Param("userId") String userId);

    /** 插入或更新记忆条目（UPSERT：冲突时更新内容） */
    @Insert("INSERT INTO agentrt_memory (id, directory, user_id, path, content, content_tokens, content_hash, created_at, updated_at) " +
            "VALUES (#{id}, #{directory}, #{userId}, #{path}, #{content}, #{contentTokens}, #{contentHash}, " +
            "#{createdAt, typeHandler=" + CHAR19 + "}, #{updatedAt, typeHandler=" + CHAR19 + "}) " +
            "ON CONFLICT (directory, user_id, path) DO UPDATE SET content = #{content}, content_tokens = #{contentTokens}, content_hash = #{contentHash}, updated_at = #{updatedAt, typeHandler=" + CHAR19 + "}")
    void insertOrUpdate(Memory memory);

    /** 更新记忆内容 */
    @Update("UPDATE agentrt_memory SET content = #{content}, content_tokens = #{contentTokens}, content_hash = #{contentHash}, " +
            "updated_at = #{updatedAt, typeHandler=" + CHAR19 + "} WHERE id = #{id}")
    void updateContent(Memory memory);

    /** 按 ID 删除记忆条目 */
    @Delete("DELETE FROM agentrt_memory WHERE id = #{id}")
    void delete(@Param("id") String id);

    /** 按目录、用户和路径删除记忆条目 */
    @Delete("DELETE FROM agentrt_memory WHERE directory = #{directory} AND user_id = #{userId} AND path = #{path}")
    void deleteByPath(@Param("directory") String directory, @Param("userId") String userId, @Param("path") String path);
}