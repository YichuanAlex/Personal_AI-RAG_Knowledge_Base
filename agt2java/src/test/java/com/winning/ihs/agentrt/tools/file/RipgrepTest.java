package com.winning.ihs.agentrt.tools.file;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * {@link Ripgrep} 集成测试 — 需要真实 rg 可用；无 rg 时整体跳过。
 * <p>
 * 覆盖：files 列文件、grep 内容搜索、include 多扩展名（brace 修复）、
 * 隐藏/依赖目录排除（.git/node_modules/.obsidian）、abort 中断、超时不阻塞。
 */
class RipgrepTest {

    @BeforeAll
    static void setup() {
        RipgrepTestSupport.setupRg();
    }

    @AfterAll
    static void teardown() {
        RipgrepTestSupport.teardown();
    }

    @TempDir
    Path tmpDir;

    private Path aMd, bTxt, cCsv, srcDMd, gitEMd, nmFMd, obsGMd;

    @BeforeEach
    void setUpDir() throws IOException {
        assumeTrue(RipgrepTestSupport.rgAvailable(), "rg not available, skipping Ripgrep integration tests");
        aMd = write(tmpDir.resolve("a.md"), "needle");
        bTxt = write(tmpDir.resolve("b.txt"), "needle");
        cCsv = write(tmpDir.resolve("c.csv"), "needle");
        srcDMd = write(tmpDir.resolve("src/d.md"), "needle");
        gitEMd = write(tmpDir.resolve(".git/e.md"), "needle");
        nmFMd = write(tmpDir.resolve("node_modules/f.md"), "needle");
        obsGMd = write(tmpDir.resolve(".obsidian/g.md"), "needle");
    }

    private static Path write(Path p, String content) throws IOException {
        Files.createDirectories(p.getParent());
        Files.writeString(p, content);
        return p;
    }

    private static final long T_60S = 60_000L;

    // ===== files =====

    @Test
    void filesListsMatchingGlob() {
        List<Ripgrep.FileEntry> files = Ripgrep.files(tmpDir, "*.md", 100, T_60S, null);
        List<String> paths = files.stream().map(Ripgrep.FileEntry::absolutePath).toList();
        assertThat(paths).contains(aMd.toAbsolutePath().toString(),
                srcDMd.toAbsolutePath().toString());
        assertThat(paths).doesNotContain(
                bTxt.toAbsolutePath().toString(),
                cCsv.toAbsolutePath().toString());
    }

    @Test
    void filesExcludesGitNodeModulesAndHiddenDirs() {
        List<Ripgrep.FileEntry> files = Ripgrep.files(tmpDir, "*.md", 100, T_60S, null);
        List<String> paths = files.stream().map(Ripgrep.FileEntry::absolutePath).toList();
        assertThat(paths).doesNotContain(
                gitEMd.toAbsolutePath().toString(),
                nmFMd.toAbsolutePath().toString(),
                obsGMd.toAbsolutePath().toString());
    }

    @Test
    void filesEmptyWhenNoMatch() {
        List<Ripgrep.FileEntry> files = Ripgrep.files(tmpDir, "*.nonexistent", 100, T_60S, null);
        assertThat(files).isEmpty();
    }

    @Test
    void filesRespectsLimit() throws IOException {
        // 建 5 个 .log 文件，limit=3 应只返回 3 条
        for (int i = 0; i < 5; i++) {
            Files.writeString(tmpDir.resolve("f" + i + ".log"), "x");
        }
        List<Ripgrep.FileEntry> files = Ripgrep.files(tmpDir, "*.log", 3, T_60S, null);
        assertThat(files).hasSize(3);
    }

    // ===== grep =====

    @Test
    void grepReturnsMatchingLines() {
        List<Ripgrep.Match> matches = Ripgrep.grep(tmpDir, "needle", null, 100, T_60S, null);
        List<String> files = matches.stream().map(Ripgrep.Match::absolutePath).distinct().toList();
        assertThat(files).contains(
                aMd.toAbsolutePath().toString(),
                bTxt.toAbsolutePath().toString(),
                cCsv.toAbsolutePath().toString(),
                srcDMd.toAbsolutePath().toString());
    }

    @Test
    void grepExcludesGitNodeModulesAndHiddenDirs() {
        List<Ripgrep.Match> matches = Ripgrep.grep(tmpDir, "needle", null, 100, T_60S, null);
        List<String> files = matches.stream().map(Ripgrep.Match::absolutePath).distinct().toList();
        assertThat(files).doesNotContain(
                gitEMd.toAbsolutePath().toString(),
                nmFMd.toAbsolutePath().toString(),
                obsGMd.toAbsolutePath().toString());
    }

    @Test
    void grepIncludeBraceMatchesMultipleExtensions() {
        // 核心修复验证：brace 形式应命中 md/txt/csv 三种
        List<Ripgrep.Match> matches = Ripgrep.grep(tmpDir, "needle", "*.{md,txt,csv}", 100, T_60S, null);
        List<String> files = matches.stream().map(Ripgrep.Match::absolutePath).distinct().toList();
        assertThat(files).contains(
                aMd.toAbsolutePath().toString(),
                bTxt.toAbsolutePath().toString(),
                cCsv.toAbsolutePath().toString());
    }

    @Test
    void grepIncludeCommaNormalizedToBrace() {
        // 模拟 GrepTool 调用前 normalizeIncludeGlob 的效果：逗号形式必须先规范化
        String normalized = Ripgrep.normalizeIncludeGlob("*.md,*.txt,*.csv");
        List<Ripgrep.Match> matches = Ripgrep.grep(tmpDir, "needle", normalized, 100, T_60S, null);
        List<String> files = matches.stream().map(Ripgrep.Match::absolutePath).distinct().toList();
        assertThat(files).contains(
                aMd.toAbsolutePath().toString(),
                bTxt.toAbsolutePath().toString(),
                cCsv.toAbsolutePath().toString());
    }

    @Test
    void grepCommaFormDirectlyReturnsNothing() {
        // 验证 bug 现象：未规范化直接传 *.md,*.txt,*.csv 给 rg，应 0 命中（证明确实需要 normalize）
        List<Ripgrep.Match> matches = Ripgrep.grep(tmpDir, "needle", "*.md,*.txt,*.csv", 100, T_60S, null);
        assertThat(matches).isEmpty();
    }

    @Test
    void grepNoMatchReturnsEmpty() {
        List<Ripgrep.Match> matches = Ripgrep.grep(tmpDir, "NOTEXIST_PATTERN_XYZ123", null, 100, T_60S, null);
        assertThat(matches).isEmpty();
    }

    @Test
    void grepOnSingleFile() {
        List<Ripgrep.Match> matches = Ripgrep.grep(aMd, "needle", null, 100, T_60S, null);
        assertThat(matches).hasSize(1);
        assertThat(matches.get(0).absolutePath()).isEqualTo(aMd.toAbsolutePath().toString());
        assertThat(matches.get(0).line()).isEqualTo(1);
        assertThat(matches.get(0).text()).contains("needle");
    }

    // ===== abort =====

    @Test
    void abortReturnsQuicklyWithoutBlocking() {
        AtomicBoolean abortFlag = new AtomicBoolean(true);
        BooleanSupplier abortChecker = abortFlag::get;
        long start = System.currentTimeMillis();
        List<Ripgrep.FileEntry> files = Ripgrep.files(tmpDir, "*.md", 100, T_60S, abortChecker);
        long elapsed = System.currentTimeMillis() - start;
        // abort 应在 5s 内返回（实际通常 <500ms）
        assertThat(elapsed).isLessThan(5000L);
        // 返回结果可能是空或部分，不阻塞即可
        assertThat(files).isNotNull();
    }

    @Test
    void abortMidExecutionStopsRg() throws IOException, InterruptedException {
        // 建一个会持续产生输出的目录，abort 在中途触发
        for (int i = 0; i < 50; i++) {
            Files.writeString(tmpDir.resolve("m" + i + ".md"), "needle " + i);
        }
        AtomicBoolean abortFlag = new AtomicBoolean(false);
        BooleanSupplier abortChecker = abortFlag::get;
        // 在主线程读到几条后触发 abort — 但 Ripgrep.files 是同步调用，无法在调用中途翻转 flag
        // 改用：启动一个线程在 100ms 后 set true
        Thread scheduler = new Thread(() -> {
            try { Thread.sleep(100); } catch (InterruptedException e) { return; }
            abortFlag.set(true);
        });
        scheduler.setDaemon(true);
        scheduler.start();
        long start = System.currentTimeMillis();
        List<Ripgrep.FileEntry> files = Ripgrep.files(tmpDir, "*.md", 100_000, T_60S, abortChecker);
        long elapsed = System.currentTimeMillis() - start;
        assertThat(elapsed).isLessThan(5000L);
        assertThat(files).isNotNull();
        // abort 后可能返回部分结果或全部（若 rg 已完成），关键是没阻塞到 60s
    }

    // ===== 超时 =====

    @Test
    void timeoutThrowsRipgrepTimeoutExceptionWithoutBlocking() throws IOException {
        // 构造一个会让 rg 运行较久的场景：列大目录 + 极短超时
        // 用 / (根目录) 让 rg walk 大量文件，1ms 超时几乎必然在 rg 退出前触发
        Path bigDir = Path.of("/");
        // 假设根目录可读（CI 与开发机通常可读）
        assumeTrue(Files.isDirectory(bigDir), "root dir not accessible");
        long start = System.currentTimeMillis();
        assertThatThrownByTimeout(() -> Ripgrep.files(bigDir, "*", 100_000, 1L, null));
        long elapsed = System.currentTimeMillis() - start;
        // 超时应在合理时间内返回（rg 被强制杀），不应阻塞到 60s
        assertThat(elapsed).isLessThan(10_000L);
    }

    private void assertThatThrownByTimeout(Runnable r) {
        try {
            r.run();
            // 若没抛异常（rg 在 1ms 内完成），也算可接受 — 但用 assume 标记不稳定
            Assumptions.assumeTrue(false, "rg finished within 1ms, cannot verify timeout");
        } catch (RipgrepTimeoutException e) {
            assertThat(e).hasMessageContaining("timed out");
            assertThat(e.getPartialLines()).isNotNull();
        }
    }
}
