package com.winning.ihs.agentrt.core.plugin;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Nested;

import static org.assertj.core.api.Assertions.assertThat;

/**
    * Tests ChatbiOutputGuardSanitizer.sanitizeFinalText() -- assumes this
    * static method exists on the Java class
 */
class ChatbiSanitizerTest {

    @Nested
    class SanitizeFinalText {

        @Test
        void stripsPreambleBeforeMarkdownTableSoFirstNonSpaceIsPipe() {
            String raw = "我将为您查询如下：\n\n| 列1 | 列2 |\n| --- | --- |";
            String out = ChatbiOutputGuardSanitizer.sanitizeFinalText(raw);
            assertThat(out.stripLeading()).startsWith("|");
        }

        @Test
        void preservesNoDataOpening() {
            String raw = "  未查到数据。\n\n说明文字";
            assertThat(ChatbiOutputGuardSanitizer.sanitizeFinalText(raw)).startsWith("未查到数据。");
        }

        @Test
        void movesJunkBeforeNoDataToStartAtNoData() {
            String raw = "让我来帮您看看。\n未查到数据。\n";
            String out = ChatbiOutputGuardSanitizer.sanitizeFinalText(raw);
            assertThat(out).startsWith("未查到数据。");
        }
    }
}