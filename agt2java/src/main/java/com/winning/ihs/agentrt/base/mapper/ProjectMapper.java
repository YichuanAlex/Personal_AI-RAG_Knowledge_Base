package com.winning.ihs.agentrt.base.mapper;

import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Map;

/**
    * Project Mapper — agentrt_project 表的 CRUD 操作
 */
@Mapper
public interface ProjectMapper {

    String CHAR19 = "com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler";

    ProjectMapper INSTANCE = null;

    @Select("SELECT * FROM agentrt_project WHERE id = #{id}")
    Map<String, Object> getById(@Param("id") String id);

    @Select("SELECT * FROM agentrt_project ORDER BY updated_at DESC")
    List<Map<String, Object>> listAll();

    @Insert("INSERT INTO agentrt_project (id, worktree, vcs, name, icon_url, icon_color, created_at, updated_at, time_initialized, sandboxes, commands) " +
            "VALUES (#{id}, #{worktree}, #{vcs}, #{name}, #{iconUrl}, #{iconColor}, " +
            "#{createdAt, typeHandler=" + CHAR19 + "}, #{updatedAt, typeHandler=" + CHAR19 + "}, " +
            "#{timeInitialized, typeHandler=" + CHAR19 + "}, #{sandboxes}, #{commands})")
    void insert(@Param("id") String id, @Param("worktree") String worktree,
                @Param("vcs") String vcs, @Param("name") String name,
                @Param("iconUrl") String iconUrl, @Param("iconColor") String iconColor,
                @Param("createdAt") long createdAt, @Param("updatedAt") long updatedAt,
                @Param("timeInitialized") Long timeInitialized,
                @Param("sandboxes") String sandboxes, @Param("commands") String commands);

    @Update("UPDATE agentrt_project SET worktree=#{worktree}, vcs=#{vcs}, name=#{name}, " +
            "icon_url=#{iconUrl}, icon_color=#{iconColor}, updated_at=#{updatedAt, typeHandler=" + CHAR19 + "}, " +
            "time_initialized=#{timeInitialized, typeHandler=" + CHAR19 + "}, sandboxes=#{sandboxes}, commands=#{commands} " +
            "WHERE id=#{id}")
    void update(@Param("id") String id, @Param("worktree") String worktree,
                @Param("vcs") String vcs, @Param("name") String name,
                @Param("iconUrl") String iconUrl, @Param("iconColor") String iconColor,
                @Param("updatedAt") long updatedAt, @Param("timeInitialized") Long timeInitialized,
                @Param("sandboxes") String sandboxes, @Param("commands") String commands);

    @Delete("DELETE FROM agentrt_project WHERE id = #{id}")
    void delete(@Param("id") String id);
}
