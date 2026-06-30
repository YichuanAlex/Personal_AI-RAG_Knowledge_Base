package com.winning.ihs.agentrt.tools.file;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * ripgrep 测试支持 — 在测试启动时探测可用 rg 并注入到 {@link RipgrepBin}，
 * 避免测试触发真实下载污染用户运行目录。
 * <p>
 * 探测顺序：PATH → 常见安装路径（Cursor 自带、homebrew、Linux usr/local）。
 * 找到则 {@link RipgrepBin#setExplicitPathForTest(String)}；
 * 否则 {@link RipgrepBin#setDownloadDisabledForTest(boolean)} 禁用下载，
 * 让被测工具走 Java fallback 路径。
 */
public final class RipgrepTestSupport {

    private RipgrepTestSupport() {}

    /** Cursor 自带 rg 的常见路径（macOS） */
    private static final List<String> CURSOR_RG_CANDIDATES = List.of(
            "/Applications/Cursor.app/Contents/Resources/app/node_modules/@vscode/ripgrep/bin/rg",
            "/Applications/Visual Studio Code.app/Contents/Resources/app/node_modules/@vscode/ripgrep/bin/rg"
    );

    /** 系统安装 rg 的常见路径 */
    private static final List<String> SYSTEM_RG_CANDIDATES = List.of(
            "/opt/homebrew/bin/rg",
            "/usr/local/bin/rg",
            "/usr/bin/rg",
            "/snap/bin/rg"
    );

    private static volatile Boolean rgAvailable;

    /** BeforeAll 调用：探测并注入 rg 路径，或禁用下载。返回 rg 是否可用。 */
    public static synchronized boolean setupRg() {
        if (rgAvailable != null) {
            return rgAvailable;
        }
        List<String> all = new ArrayList<>();
        all.addAll(CURSOR_RG_CANDIDATES);
        all.addAll(SYSTEM_RG_CANDIDATES);
        for (String cand : all) {
            Path p = Paths.get(cand);
            if (Files.isRegularFile(p) && isExecutable(p)) {
                RipgrepBin.setExplicitPathForTest(cand);
                rgAvailable = true;
                return true;
            }
        }
        // PATH 上找
        Path inPath = RipgrepBin.findInPath();
        if (inPath != null) {
            RipgrepBin.setExplicitPathForTest(inPath.toString());
            rgAvailable = true;
            return true;
        }
        // 无 rg：禁用下载，走 fallback
        RipgrepBin.setDownloadDisabledForTest(true);
        rgAvailable = false;
        return false;
    }

    /** AfterAll 调用：重置注入。 */
    public static synchronized void teardown() {
        RipgrepBin.resetForTest();
        rgAvailable = null;
    }

    /** rg 是否可用（setupRg 后可查）。 */
    public static boolean rgAvailable() {
        Boolean v = rgAvailable;
        return v != null && v;
    }

    private static boolean isExecutable(Path p) {
        try {
            return Files.isExecutable(p);
        } catch (Exception e) {
            return false;
        }
    }
}
