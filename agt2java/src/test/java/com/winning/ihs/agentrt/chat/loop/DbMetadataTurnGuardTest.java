package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;
import com.winning.ihs.agentrt.tools.db.DbMetadataIntent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DbMetadataTurnGuardTest {

    @Test
    void resolveSchemaActionForTableCount() {
        assertThat(DbMetadataTurnGuard.resolveSchemaAction(DbMetadataIntent.TABLE_COUNT)).isEqualTo("datasources");
    }

    @Test
    void resolveSchemaActionForDomainList() {
        assertThat(DbMetadataTurnGuard.resolveSchemaAction(DbMetadataIntent.DOMAIN_LIST)).isEqualTo("domains");
    }

    @Test
    void detectsFabricatedTableNamesAgainstToolOutput() {
        String toolOutput = "可用数据源：\n- primary (oracle) | 域=20, 表=4085 | 可用";
        String fabricated = """
                ### 域：MEDICAL — 9 张表
                | 序号 | 表名 | 说明 |
                | 1 | DOCTOR | 医生信息 |
                | 2 | PATIENT | 患者信息 |
                """;
        assertThat(DbMetadataTurnGuard.looksLikeFabricatedMetadata(fabricated, toolOutput)).isTrue();
    }

    @Test
    void acceptsGroundedTableCount() {
        String toolOutput = "可用数据源：\n- primary (oracle) | 域=20, 表=4085 | 可用";
        String grounded = "primary 数据源共有 20 个域、4085 张表。";
        assertThat(DbMetadataTurnGuard.looksLikeFabricatedMetadata(grounded, toolOutput)).isFalse();
    }

    @Test
    void hasSuccessfulDbSchemaWhenCompletedToolPresent() {
        ChatMessage msg = new ChatMessage();
        msg.setParts(new ArrayList<>());
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .tool("db_schema")
                .state(ToolState.completed(
                        Map.of("action", "datasources"),
                        "primary | 表=4085",
                        "数据源列表",
                        Map.of("action", "datasources"),
                        System.currentTimeMillis()))
                .build();
        msg.getParts().add(part);
        assertThat(DbMetadataTurnGuard.hasSuccessfulDbSchema(msg)).isTrue();
    }

    @Test
    void shouldNudgeWhenConcreteClaimsWithoutToolOutput() {
        ChatMessage msg = new ChatMessage();
        msg.setParts(new ArrayList<>());
        msg.getParts().add(MessagePart.builder()
                .type(MsgPartType.TEXT)
                .text("当前共有 13 张表。")
                .build());
        assertThat(DbMetadataTurnGuard.shouldNudgeForUngroundedMetadata(
                DbMetadataIntent.TABLE_COUNT, msg, true, 0)).isTrue();
    }
}
