package com.winning.ihs.agentrt.chat.group;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** GroupBlackboard 读写 + seq 单调性校验。 */
class GroupBlackboardTest {

    @TempDir
    Path tempDir;

    @Test
    void seqIsMonotonicAndPersisted() {
        Path ws = tempDir.resolve("ws-seq");
        GroupBlackboard board = GroupBlackboard.forWorkspace(ws);
        long a = board.nextSeq();
        long b = board.nextSeq();
        long c = board.nextSeq();
        assertThat(a).isLessThan(b);
        assertThat(b).isLessThan(c);
        assertThat(board.currentSeq()).isEqualTo(c);
    }

    @Test
    void summaryArtifactsRoundTrip() {
        Path ws = tempDir.resolve("ws-files");
        GroupBlackboard board = GroupBlackboard.forWorkspace(ws);

        board.writeSummary("最终结论：买A弃B");
        assertThat(board.readSummary()).contains("买A弃B");

        board.writeArtifact("情绪主线席-1.md", "情绪高潮期，主线为AI");
        assertThat(board.listArtifacts()).anyMatch(n -> n.contains("情绪主线席"));
    }

    @Test
    void appendThreadAccumulatesAndAdvancesSeq() {
        Path ws = tempDir.resolve("ws-thread");
        GroupBlackboard board = GroupBlackboard.forWorkspace(ws);
        long before = board.currentSeq();
        board.appendThread("资金验真席", "主力净流入确认", Map.of("stance", "agree"));
        board.appendThread("风控排雷席", "无解禁风险", Map.of("stance", "agree"));
        assertThat(board.currentSeq()).isGreaterThan(before + 1);
        String thread = board.readThread();
        assertThat(thread).contains("资金验真席").contains("风控排雷席").contains("主力净流入确认");
    }
}
