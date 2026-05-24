package com.winning.ihs.agentrt.sess.content;

import com.winning.ihs.agentrt.base.utils.Bus;
import com.winning.ihs.agentrt.base.utils.BusEvent;

/**
 * Session header service — mirrors TS session/header/SessionHeaderService.ts 1:1.
 *
 * TS SessionHeaderService:
 * - Updates session title/header based on conversation content
 * - Generates titles via LLM (title agent) when user sends first message
 *
 * Java adaptation: delegates to PromptService for LLM title generation.
 */
// 会话标题服务，对应 TS 侧的 SessionHeaderService.ts，负责根据对话内容更新会话标题，Java 侧委托 PromptService 生成标题
public class SessionHeaderService {

    // ===== 事件定义 — 对应 TS 侧的 Session.Event.HeaderUpdated =====

    // 标题更新事件定义，发布时携带会话标识和标题
    public static final BusEvent.Definition<HeaderUpdatedPayload> EventHeaderUpdated = BusEvent.define(
            "session.header.updated",
            HeaderUpdatedPayload.class
    );

    // 标题更新事件载荷内部类，携带会话标识和新标题
    public static class HeaderUpdatedPayload {
        private String sessionID; // 会话标识
        private String title; // 新标题

        public HeaderUpdatedPayload() { }

        public HeaderUpdatedPayload(String sessionID, String title) {
            this.sessionID = sessionID;
            this.title = title;
        }

        public String getSessionID() { return this.sessionID; }
        public void setSessionID(String sessionID) { this.sessionID = sessionID; }
        public String getTitle() { return this.title; }
        public void setTitle(String title) { this.title = title; }

        public static Builder builder() { return new Builder(); }
    }

    // 标题更新事件载荷构建器内部类
    public static class Builder {
        private String sessionID;
        private String title;

        public Builder sessionID(String sessionID) { this.sessionID = sessionID; return this; }
        public Builder title(String title) { this.title = title; return this; }
        public HeaderUpdatedPayload build() { return new HeaderUpdatedPayload(sessionID, title); }
    }

    /**
     * Update session header/title — mirrors TS SessionHeaderService.updateTitle.
     *
     * @param sessionID Session ID
     * @param title New title
     */
    // 更新会话标题，发布标题更新事件
    public static void updateTitle(String sessionID, String title) {
        Bus.publish(EventHeaderUpdated, HeaderUpdatedPayload.builder()
                .sessionID(sessionID)
                .title(title)
                .build());
    }

    /**
     * Generate title from message content — mirrors TS SessionHeaderService.generateTitle.
     *
     * Uses the "title" agent to generate a short title from user's first text.
     *
     * @param sessionID Session ID
     * @param content User's first message text content
     * @return Generated title (simplified — uses first line of content)
     */
    // 从消息内容生成会话标题，简化版：取首行最多50字符，完整版将通过 PromptService 调用 LLM
    public static String generateTitle(String sessionID, String content) {
        if (content == null || content.isEmpty()) return "New Session";

        // 简化标题生成 — 对应 TS 侧的 title agent LLM 调用
        // 完整 LLM 标题生成将通过 PromptService 使用 "title" agent
        String firstLine = content.split("\n")[0];
        if (firstLine.length() > 50) {
            firstLine = firstLine.substring(0, 50) + "...";
        }
        return firstLine;
    }
}