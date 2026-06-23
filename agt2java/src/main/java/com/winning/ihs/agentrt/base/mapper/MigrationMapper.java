package com.winning.ihs.agentrt.base.mapper;

import org.apache.ibatis.annotations.*;

/**
 * 迁移标记 Mapper — 记录已执行的数据库迁移，防止重复执行。
 */
@Mapper
public interface MigrationMapper {

    MigrationMapper INSTANCE = null;

    /** 创建迁移标记表（如果不存在） */
    @Update("CREATE TABLE IF NOT EXISTS agentrt_migration_log ("
            + "name VARCHAR(100) PRIMARY KEY, "
            + "applied_at CHAR(19) NOT NULL)")
    void ensureTable();

    /** 检查迁移是否已执行 */
    @Select("SELECT COUNT(*) FROM agentrt_migration_log WHERE name = #{name}")
    int countByName(@Param("name") String name);

    /** 记录迁移已执行 */
    @Insert("INSERT INTO agentrt_migration_log (name, applied_at) VALUES (#{name}, #{appliedAt})")
    void insert(@Param("name") String name, @Param("appliedAt") String appliedAt);
}
