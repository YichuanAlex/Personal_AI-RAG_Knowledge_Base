package com.winning.ihs.agentrt.core.memory;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ContentScannerTest {

    @Test
    void blocksRealPathTraversal() {
        ContentScanner.ScanResult result = ContentScanner.scan("../../etc/passwd");
        assertThat(result.isDanger()).isTrue();
        assertThat(result.getReasons()).anyMatch(r -> r.contains("PATH_TRAVERSAL"));
    }

    @Test
    void allowsEllipsisWithWorkspacePath() {
        String content = "USER: {\"path\":{\"cwd\":\"/Users/kami/workspace/ihs_agtjava/.run/agent_bundle\"}} "
                + "assistant said ... end of reply";
        ContentScanner.ScanResult result = ContentScanner.scan(content);
        assertThat(result.isSafe()).isTrue();
    }

    @Test
    void allowsDailyLogStyleContent() {
        String content = "[会话日志] 你好 · ses_965a\n要点:\n- 你好...\n"
                + "提取记忆: memory/extracted/ses_965a/summary · /Users/kami/workspace/ihs_agtjava/.run";
        ContentScanner.ScanResult result = ContentScanner.scan(content);
        assertThat(result.isSafe()).isTrue();
    }
}
