package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.msg.core.MessageCreate;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MemoryMarkdownTest {

    @Test
    void dailySessionLog_startsWithHeading() {
        String md = MemoryMarkdown.dailySessionLog("标题", "ses_1", "2025-01-01", "2025-01-02",
                2, 3, "- 要点一\n", null);
        assertThat(md).startsWith("## 会话日志");
        assertThat(md).contains("| session | `ses_1` |");
        assertThat(md).contains("### 要点");
    }

    @Test
    void sessionExcerpt_usesMarkdownSections() {
        String md = MemoryMarkdown.sessionExcerpt("ses_x", "- 我喜欢 Java\n",
                List.of("如何实现 DailyJob"), List.of("好的"));
        assertThat(md).startsWith("## 会话摘录");
        assertThat(md).contains("### 摘录");
        assertThat(md).contains("### 用户");
        assertThat(md).doesNotContain("USER: {");
    }

    @Test
    void plainTextFromMessage_ignoresDataJson() {
        var msg = MessageCreate.createUserMessage("s1", "可见正文");
        msg.getInfo().setData("{\"agent\":\"hidden\"}");
        assertThat(MemoryMarkdown.plainTextFromMessage(msg, 500)).isEqualTo("可见正文");
    }

    @Test
    void consolidatedMemory_replacesPipeMerge() {
        Memory m = new Memory();
        m.setDirectory("daily");
        m.setPath("sessions/s1/summary");
        m.setContent("## 会话日志\n\n- 要点");
        String md = MemoryMarkdown.consolidatedMemory(List.of(m));
        assertThat(md).startsWith("## 整合记忆");
        assertThat(md).contains("### 来源");
        assertThat(md).doesNotContain("[整合]");
    }

    @Test
    void archiveSession_isMarkdown() {
        String md = MemoryMarkdown.archiveSession("ses_a", "usr_1", "你好", "2025-05-30 12:00");
        assertThat(md).startsWith("## 会话归档");
        assertThat(md).contains("你好");
    }

    @Test
    void longTermSummary_wrapsPlainText() {
        assertThat(MemoryMarkdown.longTermSummary("纯文本摘要")).startsWith("## 长期摘要");
        assertThat(MemoryMarkdown.longTermSummary("## 已有标题\n\n内容")).startsWith("## 已有标题");
    }
}
