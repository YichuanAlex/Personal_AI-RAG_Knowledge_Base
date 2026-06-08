package com.winning.ihs.agentrt.base.mapper;

import com.winning.ihs.agentrt.base.model.Compact;
import org.apache.ibatis.annotations.*;

/**
    * agentrt_compact 表持久化 — 每会话一行压缩上下文
 */
@Mapper
public interface CompactMapper {

    String CHAR19 = "com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler";

    @Insert("INSERT INTO agentrt_compact (session_id, compact_data, last_covered_msg_id, " +
            "layer, token_count, compact_at, created_at, updated_at) " +
            "VALUES (#{sessionId}, #{compactData}, #{lastCoveredMsgId}, " +
            "#{layer}, #{tokenCount}, #{compactAt, typeHandler=" + CHAR19 + "}, " +
            "#{createdAt, typeHandler=" + CHAR19 + "}, #{updatedAt, typeHandler=" + CHAR19 + "})")
    void insertRow(Compact row);

    @Update("UPDATE agentrt_compact SET compact_data = #{compactData}, " +
            "last_covered_msg_id = #{lastCoveredMsgId}, layer = #{layer}, " +
            "token_count = #{tokenCount}, compact_at = #{compactAt, typeHandler=" + CHAR19 + "}, " +
            "updated_at = #{updatedAt, typeHandler=" + CHAR19 + "} " +
            "WHERE session_id = #{sessionId}")
    void updateRow(Compact row);

    @Select("SELECT session_id AS sessionId, compact_data AS compactData, " +
            "last_covered_msg_id AS lastCoveredMsgId, layer, token_count AS tokenCount, " +
            "compact_at AS compactAt, created_at AS createdAt, updated_at AS updatedAt " +
            "FROM agentrt_compact WHERE session_id = #{sessionId}")
    @Results({
        @Result(property = "compactAt", column = "compactAt", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "createdAt", column = "createdAt", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updatedAt", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    Compact selectBySessionId(@Param("sessionId") String sessionId);

    @Delete("DELETE FROM agentrt_compact WHERE session_id = #{sessionId}")
    void deleteBySessionId(@Param("sessionId") String sessionId);
}