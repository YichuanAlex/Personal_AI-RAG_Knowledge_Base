package com.winning.ihs.agentrt.tools.file;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * ripgrep 进程封装 — 对齐 TS {@code Ripgrep.ts}。
 * <p>
 * 提供 glob（列文件）与 grep（内容搜索）两类操作，统一特征：
 * <ul>
 *   <li><b>进程级隔离</b>：用 {@code ProcessBuilder} + {@code waitFor(timeout)} + {@code destroyForcibly}，
 *       rg 子进程的 stat 阻塞、符号链接环、FUSE 挂载点都不会拖死 JVM 主线程</li>
 *   <li><b>abort 可中断</b>：传入 {@code BooleanSupplier}，循环检查并强制终止子进程</li>
 *   <li><b>流式读取</b>：stdout 逐行收集，达到 limit 提前停止；stderr 单独线程 drain 防管道阻塞</li>
 *   <li><b>部分结果</b>：超时/abort 时返回已收集的行，不丢失已完成部分</li>
 * </ul>
 */
public final class Ripgrep {

    private static final Logger log = LoggerFactory.getLogger(Ripgrep.class);

    /** rg 默认排除的目录 glob — 与 TS GrepTool `--glob='!.git'` 对齐，并追加常见噪声目录，
     *  与 {@link GlobTool#shouldSkipDirectory} 保持一致，确保主路径与 fallback 行为统一。
     *  <p>注意：rg {@code --files} 模式下 {@code !.git/**} 不生效，须用 {@code !.git} 排除目录本身。 */
    private static final List<String> DEFAULT_EXCLUDE_GLOBS = List.of(
            "!.git",
            "!.hg",
            "!.svn",
            "!.obsidian",
            "!.idea",
            "!.vscode",
            "!node_modules",
            "!bower_components",
            "!__pycache__",
            "!target",
            "!build",
            "!dist"
    );

    /** rg 无匹配返回 exit=1，视为正常；exit=2 表示部分错误（如某文件无权限），有输出时仍可用 */
    private static final int EXIT_NO_MATCH = 1;
    private static final int EXIT_PARTIAL_ERROR = 2;

    private Ripgrep() {}

    /** glob 命中条目。 */
    public record FileEntry(String absolutePath, long mtimeMillis) {}

    /** grep 命中行。 */
    public record Match(String absolutePath, int line, String text) {}

    /**
     * 列出 {@code cwd} 下匹配 {@code globPattern} 的文件，按 mtime 倒序，最多 {@code limit} 条。
     *
     * @param cwd         搜索根目录（绝对路径）
     * @param globPattern glob 模式（如 {@code *.java} 或 {@code src/.+.txt}），透传给 rg {@code --glob}
     * @param limit       最多返回条数（达到即停止 rg 进程）
     * @param timeoutMs   进程总超时；超时强制终止并抛 {@link RipgrepTimeoutException}
     * @param abortChecker 返回 true 时立即终止子进程并返回部分结果
     * @return 文件绝对路径列表（已按 mtime 倒序）
     */
    public static List<FileEntry> files(Path cwd, String globPattern, int limit,
                                        long timeoutMs, BooleanSupplier abortChecker) {
        Path rg = RipgrepBin.filepath();
        List<String> args = new ArrayList<>(List.of(
                rg.toString(), "--files", "--hidden", "--no-ignore-vcs",
                "--glob", globPattern
        ));
        for (String g : DEFAULT_EXCLUDE_GLOBS) {
            args.add("--glob"); args.add(g);
        }
        args.add(cwd.toString());

        List<String> rawLines = runRg(args, cwd, limit, timeoutMs, abortChecker);
        List<FileEntry> entries = new ArrayList<>(rawLines.size());
        for (String line : rawLines) {
            String abs = toAbsolute(cwd, line);
            long mtime = safeMtime(abs);
            entries.add(new FileEntry(abs, mtime));
        }
        entries.sort((a, b) -> Long.compare(b.mtimeMillis(), a.mtimeMillis()));
        return entries;
    }

    /**
     * 在 {@code cwd} 下按正则搜索文件内容，按 mtime 倒序聚合匹配行，最多 {@code limit} 条匹配。
     *
     * @param cwd         搜索根目录或单个文件
     * @param pattern     正则（透传给 rg {@code --regexp}）
     * @param includeGlob 可选的 include glob（已规范化为 brace 形式）；null 表示不限制
     * @param limit       最多返回匹配条数
     * @param timeoutMs   进程总超时
     * @param abortChecker abort 检查
     * @return 匹配行列表（已按文件 mtime 倒序）
     */
    public static List<Match> grep(Path cwd, String pattern, String includeGlob, int limit,
                                   long timeoutMs, BooleanSupplier abortChecker) {
        Path rg = RipgrepBin.filepath();
        List<String> args = new ArrayList<>(List.of(
                rg.toString(),
                "-nH", "--hidden", "--no-messages",
                "--field-match-separator=|",
                "--max-filesize", String.valueOf(FsToolLimits.MAX_GREP_FILE_BYTES),
                "--regexp", pattern
        ));
        if (includeGlob != null && !includeGlob.isBlank()) {
            args.add("--glob"); args.add(includeGlob);
        }
        for (String g : DEFAULT_EXCLUDE_GLOBS) {
            args.add("--glob"); args.add(g);
        }
        args.add(cwd.toString());

        List<String> rawLines = runRg(args, cwd, limit, timeoutMs, abortChecker);
        List<Match> matches = new ArrayList<>(rawLines.size());
        for (String line : rawLines) {
            Match m = parseMatchLine(cwd, line);
            if (m != null) matches.add(m);
        }
        // 按文件 mtime 倒序聚合（同文件保持原行号顺序）
        java.util.Map<String, Long> fileMtimes = new java.util.HashMap<>();
        for (Match m : matches) {
            fileMtimes.computeIfAbsent(m.absolutePath(), Ripgrep::safeMtime);
        }
        matches.sort((a, b) -> {
            int c = Long.compare(
                    fileMtimes.getOrDefault(b.absolutePath(), 0L),
                    fileMtimes.getOrDefault(a.absolutePath(), 0L));
            if (c != 0) return c;
            return Integer.compare(a.line(), b.line());
        });
        return matches;
    }

    /**
     * 把模型常见的逗号多扩展名写法规范化为 rg --glob 支持的 brace 形式。
     * <p>
     * rg {@code --glob}（picomatch）不支持 {@code *.md,*.txt,*.csv}（逗号会被当字面量），
     * 但支持 {@code *.{md,txt,csv}}。本方法把前者转成后者；已是 brace 或单扩展名则原样返回。
     * <p>
     * 规则：
     * <ul>
     *   <li>含 {@code {} } → 原样返回</li>
     *   <li>含 {@code /} 或 {@code **}（按路径过滤，如 {@code src/root.txt}）→ 原样返回</li>
     *   <li>含逗号且各段都是 {@code *.ext} 形式 → 合并为 {@code *.{ext1,ext2,...}}</li>
     *   <li>单个 {@code *.ext} → 原样返回</li>
     * </ul>
     */
    public static String normalizeIncludeGlob(String include) {
        if (include == null || include.isBlank()) return include;
        String t = include.trim();
        if (t.contains("{") || t.contains("}")) return t;
        if (t.contains("**")) return t;
        if (t.contains("/")) {
            // rg --glob 不支持裸相对路径如 src/root.txt（picomatch 不按路径精确匹配），
            // 需前置 **/ 才能匹配任意层级下该路径；与原 PathMatcher("glob:src/root.txt") 语义对齐
            return "**/" + t;
        }
        if (!t.contains(",")) return t;
        String[] parts = t.split(",");
        List<String> exts = new ArrayList<>();
        for (String p : parts) {
            String pp = p.trim();
            if (pp.isEmpty()) continue;
            if (pp.startsWith("*.")) {
                exts.add(pp.substring(2));
            } else {
                // 含非 *.ext 形式，无法安全合并，原样返回避免误转换
                return t;
            }
        }
        if (exts.isEmpty()) return t;
        return "*." + "{" + String.join(",", exts) + "}";
    }

    // ===== 内部 =====

    /**
     * 执行 rg 子进程，返回 stdout 行列表。
     * <p>
     * 超时抛 {@link RipgrepTimeoutException}（带部分行）；abort 返回部分行；
     * rg exit=1（无匹配）返回空列表；exit=2 且有输出视为部分成功。
     */
    private static List<String> runRg(List<String> args, Path cwd, int limit,
                                      long timeoutMs, BooleanSupplier abortChecker) {
        ProcessBuilder pb = new ProcessBuilder(args);
        // cwd 可能是文件（单文件搜索）— pb.directory 必须是目录，取父目录
        pb.directory((java.nio.file.Files.isDirectory(cwd) ? cwd : cwd.getParent()).toFile());
        pb.redirectErrorStream(false);
        Process p;
        try {
            p = pb.start();
        } catch (IOException e) {
            throw new RipgrepUnavailableException("Failed to start rg: " + e.getMessage(), e);
        }

        // stderr 单独线程 drain，避免管道写满阻塞 rg
        StringBuilder stderrBuf = new StringBuilder();
        Thread stderrDrain = new Thread(() -> {
            try (InputStream err = p.getErrorStream();
                 BufferedReader r = new BufferedReader(new InputStreamReader(err, StandardCharsets.UTF_8))) {
                String l;
                while ((l = r.readLine()) != null) {
                    if (stderrBuf.length() < 4096) {
                        stderrBuf.append(l).append('\n');
                    }
                }
            } catch (IOException ignored) {
            }
        }, "rg-stderr-drain");
        stderrDrain.setDaemon(true);
        stderrDrain.start();

        List<String> collected = new ArrayList<>();
        boolean aborted = false;
        boolean timedOut = false;
        boolean limitReached = false;
        long deadline = System.currentTimeMillis() + timeoutMs;

        try (InputStream out = p.getInputStream();
             BufferedReader reader = new BufferedReader(new InputStreamReader(out, StandardCharsets.UTF_8))) {
            while (true) {
                if (abortChecker != null && abortChecker.getAsBoolean()) {
                    aborted = true;
                    break;
                }
                if (System.currentTimeMillis() >= deadline) {
                    timedOut = true;
                    break;
                }
                if (reader.ready()) {
                    String line = reader.readLine();
                    if (line == null) break;
                    collected.add(line);
                    if (limit > 0 && collected.size() >= limit) {
                        limitReached = true;
                        break;
                    }
                } else if (!p.isAlive()) {
                    // 进程已退出但缓冲区可能还有残余，读完
                    String line;
                    while ((line = reader.readLine()) != null) {
                        collected.add(line);
                        if (limit > 0 && collected.size() >= limit) {
                            limitReached = true;
                            break;
                        }
                    }
                    break;
                } else {
                    // 无数据且进程仍在，短睡避免 busy-loop（deadline 会兜底）
                    try {
                        Thread.sleep(2);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        aborted = true;
                        break;
                    }
                }
            }
        } catch (IOException e) {
            log.warn("rg stdout read error: {}", e.getMessage());
        }

        // 收尾：limit/abort/timeout 都可能让 rg 仍活着，强制终止并等待
        if (p.isAlive()) {
            destroyForcibly(p);
        }
        try {
            if (!p.waitFor(Math.min(500L, Math.max(1L, deadline - System.currentTimeMillis())),
                    java.util.concurrent.TimeUnit.MILLISECONDS)) {
                // 仍未退出，标记 timedOut（通常仅在 deadline 触发时）
                if (!aborted && collected.isEmpty()) {
                    timedOut = true;
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        try { stderrDrain.join(500); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }

        if (aborted) {
            log.debug("rg aborted, returning {} partial lines", collected.size());
            return collected;
        }
        if (limitReached) {
            // limit 提前停止：rg 被 destroyForcibly 杀（exit=137），属正常，返回已收集结果
            log.debug("rg limit reached ({}), returning {} lines", limit, collected.size());
            return collected;
        }
        if (timedOut) {
            throw new RipgrepTimeoutException(
                    "rg timed out after " + timeoutMs + "ms (args=" + String.join(" ", args) + ")",
                    collected);
        }
        int exit = p.exitValue();
        if (exit == 0 || exit == EXIT_NO_MATCH || exit == EXIT_PARTIAL_ERROR) {
            if (exit == EXIT_PARTIAL_ERROR && stderrBuf.length() > 0) {
                log.warn("rg partial error: {}", stderrBuf.toString().trim());
            }
            return collected;
        }
        throw new RipgrepUnavailableException(
                "rg exited " + exit + ": " + stderrBuf.toString().trim());
    }

    private static void destroyForcibly(Process p) {
        try {
            p.destroyForcibly();
        } catch (Exception ignored) {
        }
    }

    private static String toAbsolute(Path cwd, String line) {
        if (line == null || line.isBlank()) return line;
        Path p = Path.of(line);
        if (p.isAbsolute()) return p.normalize().toString();
        return cwd.resolve(p).toAbsolutePath().normalize().toString();
    }

    public static Match parseMatchLine(Path cwd, String line) {
        if (line == null || line.isBlank()) return null;
        // rg --field-match-separator=| 输出: file|lineno|text
        // 用 limit=3 保护 text 中含 | 的情况；file 中含 | 极罕见，按 TS 同样语义接受
        String[] parts = line.split("\\|", 3);
        if (parts.length < 3) return null;
        String fileRaw = parts[0];
        int lineNo;
        try {
            lineNo = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            return null;
        }
        String text = parts[2];
        String abs = toAbsolute(cwd, fileRaw);
        return new Match(abs, lineNo, text);
    }

    private static long safeMtime(String absPath) {
        try {
            return java.nio.file.Files.getLastModifiedTime(Path.of(absPath)).toMillis();
        } catch (Exception e) {
            return 0L;
        }
    }
}
