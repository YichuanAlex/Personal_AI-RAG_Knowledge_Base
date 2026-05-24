package com.winning.ihs.agentrt.base.mapper;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import org.apache.ibatis.annotations.*;
import java.util.List;

/**
 * Message / Part 持久化 — 对齐 TS PgSessionStore（data JSON 列）。
 */
@Mapper
public interface MessageMapper {

    String CHAR19 = "com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler";

    MessageMapper INSTANCE = null;

    @Insert("INSERT INTO agentrt_message (id, session_id, created_at, updated_at, data) " +
            "VALUES (#{id}, #{sessionId}, #{createdAt, typeHandler=" + CHAR19 + "}, " +
            "#{updatedAt, typeHandler=" + CHAR19 + "}, #{data})")
    void insertMessageRow(MessageInfo row);

    @Update("UPDATE agentrt_message SET data = #{data}, updated_at = #{updatedAt, typeHandler=" + CHAR19 + "} " +
            "WHERE id = #{id}")
    void updateMessageRow(MessageInfo row);

    @Select("SELECT id, session_id AS sessionId, created_at AS createdAt, updated_at AS updatedAt, data " +
            "FROM agentrt_message WHERE session_id = #{sessionId} ORDER BY created_at ASC, id ASC")
    @Results({
        @Result(property = "createdAt", column = "createdAt", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updatedAt", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    List<MessageInfo> listMessageRows(@Param("sessionId") String sessionId);

    @Select("SELECT id, session_id AS sessionId, created_at AS createdAt, updated_at AS updatedAt, data " +
            "FROM agentrt_message WHERE id = #{id}")
    @Results({
        @Result(property = "createdAt", column = "createdAt", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updatedAt", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    MessageInfo getMessageRow(@Param("id") String id);

    @Delete("DELETE FROM agentrt_message WHERE session_id = #{sessionId}")
    void deleteMessagesBySession(@Param("sessionId") String sessionId);

    @Insert("INSERT INTO agentrt_part (id, message_id, session_id, created_at, updated_at, data) " +
            "VALUES (#{id}, #{messageID}, #{sessionID}, #{rowCreatedAt, typeHandler=" + CHAR19 + "}, " +
            "#{rowUpdatedAt, typeHandler=" + CHAR19 + "}, #{data})")
    void insertPartRow(MessagePart row);

    @Update("UPDATE agentrt_part SET data = #{data}, updated_at = #{rowUpdatedAt, typeHandler=" + CHAR19 + "} " +
            "WHERE id = #{id}")
    void updatePartRow(MessagePart row);

    @Select("SELECT id, message_id AS messageID, session_id AS sessionID, created_at AS rowCreatedAt, " +
            "updated_at AS rowUpdatedAt, data FROM agentrt_part WHERE message_id = #{messageId} ORDER BY id ASC")
    @Results({
        @Result(property = "rowCreatedAt", column = "rowCreatedAt", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "rowUpdatedAt", column = "rowUpdatedAt", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    List<MessagePart> listPartRowsByMessage(@Param("messageId") String messageId);

    @Select("SELECT id, message_id AS messageID, session_id AS sessionID, created_at AS rowCreatedAt, " +
            "updated_at AS rowUpdatedAt, data FROM agentrt_part WHERE id = #{id}")
    @Results({
        @Result(property = "rowCreatedAt", column = "rowCreatedAt", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "rowUpdatedAt", column = "rowUpdatedAt", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    MessagePart getPartRow(@Param("id") String id);

    @Select("SELECT id, message_id AS messageID, session_id AS sessionID, created_at AS rowCreatedAt, " +
            "updated_at AS rowUpdatedAt, data FROM agentrt_part WHERE session_id = #{sessionId} ORDER BY created_at ASC, id ASC")
    @Results({
        @Result(property = "rowCreatedAt", column = "rowCreatedAt", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "rowUpdatedAt", column = "rowUpdatedAt", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    List<MessagePart> listPartRowsBySession(@Param("sessionId") String sessionId);

    @Delete("DELETE FROM agentrt_part WHERE id = #{id}")
    void deletePart(@Param("id") String id);

    @Delete("DELETE FROM agentrt_part WHERE message_id = #{messageId}")
    void deletePartsByMessage(@Param("messageId") String messageId);
}
