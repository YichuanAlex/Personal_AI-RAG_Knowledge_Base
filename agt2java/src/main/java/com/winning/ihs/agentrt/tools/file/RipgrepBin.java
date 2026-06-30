package com.winning.ihs.agentrt.tools.file;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.storage.RunDirResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * rg 二进制解析与按需下载 — 对齐 TS {@code RipgrepBin.ts}。
 * <p>
 * 解析优先级：
 * <ol>
 *   <li>系统 PATH 上的 {@code rg}（遍历 PATH 环境变量，避免 spawn {@code which} 的平台差异）</li>
 *   <li>{@code <agentrt.root-dir>/bin/rg}（已下载的本地副本）</li>
 *   <li>下载 GitHub release 14.1.1 到本地 bin 目录并解压</li>
 * </ol>
 * 任何一步成功后缓存路径；下载失败抛 {@link RipgrepUnavailableException}，下次调用重试（不缓存失败）。
 */
public final class RipgrepBin {

    private static final Logger log = LoggerFactory.getLogger(RipgrepBin.class);

    /** rg 官方 release 版本，与 TS RipgrepBin 保持一致 */
    static final String VERSION = "14.1.1";
    static final long DOWNLOAD_TIMEOUT_MS = 8000L;

    /** 平台 → release asset 标识，键 = "{arch}-{os}"，与 TS PLATFORM 一致 */
    private static final Map<String, Platform> PLATFORMS = Map.of(
            "aarch64-mac", new Platform("aarch64-apple-darwin", "tar.gz"),
            "x86_64-mac", new Platform("x86_64-apple-darwin", "tar.gz"),
            "aarch64-linux", new Platform("aarch64-unknown-linux-gnu", "tar.gz"),
            "x86_64-linux", new Platform("x86_64-unknown-linux-musl", "tar.gz"),
            "x86_64-win", new Platform("x86_64-pc-windows-msvc", "zip")
    );

    /** 测试注入：显式指定 rg 路径，绕过 PATH/下载逻辑 */
    private static volatile String explicitPathForTest;
    /** 测试注入：禁用下载（模拟离线），让 filepath() 在无 rg 时抛 RipgrepUnavailableException */
    private static volatile boolean downloadDisabledForTest;

    private static final AtomicReference<Path> resolved = new AtomicReference<>();

    private RipgrepBin() {}

    /** 返回可用 rg 可执行路径；首次调用可能触发下载。 */
    public static Path filepath() {
        Path cached = resolved.get();
        if (cached != null) {
            return cached;
        }
        Path p = doResolve();
        resolved.compareAndSet(null, p);
        return p;
    }

    /** rg 是否可用（不触发下载，仅检查 PATH 或已下载的本地副本）。 */
    public static boolean isAvailable() {
        if (explicitPathForTest != null) {
            return Files.isExecutable(Path.of(explicitPathForTest));
        }
        Path inPath = findInPath();
        if (inPath != null) {
            return true;
        }
        Path local = resolveBinDir().resolve("rg" + (isWindows() ? ".exe" : ""));
        return Files.isRegularFile(local) && isExecutable(local);
    }

    /** 测试专用：显式指定 rg 路径并清空缓存。 */
    static void setExplicitPathForTest(String path) {
        explicitPathForTest = path;
        resolved.set(null);
    }

    /** 测试专用：禁用下载（离线模拟）。 */
    static void setDownloadDisabledForTest(boolean disabled) {
        downloadDisabledForTest = disabled;
        resolved.set(null);
    }

    /** 测试专用：重置所有注入并清空缓存。 */
    static void resetForTest() {
        explicitPathForTest = null;
        downloadDisabledForTest = false;
        resolved.set(null);
    }

    private static Path doResolve() {
        if (explicitPathForTest != null) {
            Path p = Path.of(explicitPathForTest);
            if (!Files.isRegularFile(p) || !isExecutable(p)) {
                throw new RipgrepUnavailableException("Explicit rg path not executable: " + p);
            }
            return p;
        }
        Path inPath = findInPath();
        if (inPath != null) {
            log.info("RipgrepBin: using rg from PATH: {}", inPath);
            return inPath;
        }
        Path binDir = resolveBinDir();
        String exeName = "rg" + (isWindows() ? ".exe" : "");
        Path local = binDir.resolve(exeName);
        if (Files.isRegularFile(local) && isExecutable(local)) {
            log.info("RipgrepBin: using local rg: {}", local);
            return local;
        }
        if (downloadDisabledForTest) {
            throw new RipgrepUnavailableException("rg not found and download disabled for test");
        }
        return downloadAndExtract(binDir, local);
    }

    /** 遍历 PATH 环境变量查找可执行 rg；找不到返回 null。 */
    static Path findInPath() {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null || pathEnv.isBlank()) {
            return null;
        }
        String exeName = "rg" + (isWindows() ? ".exe" : "");
        for (String dir : pathEnv.split(isWindows() ? ";" : ":")) {
            if (dir.isBlank()) continue;
            Path candidate = Paths.get(dir).resolve(exeName);
            if (Files.isRegularFile(candidate) && isExecutable(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private static Path resolveBinDir() {
        Path rootDir = RunDirResolver.resolveRootDir(AgentRTProp.INSTANCE);
        Path binDir = rootDir.resolve("bin");
        try {
            Files.createDirectories(binDir);
        } catch (IOException e) {
            throw new RipgrepUnavailableException("Cannot create bin dir: " + binDir, e);
        }
        return binDir;
    }

    private static Path downloadAndExtract(Path binDir, Path targetPath) {
        String platformKey = currentPlatformKey();
        Platform platform = PLATFORMS.get(platformKey);
        if (platform == null) {
            throw new RipgrepUnavailableException(
                    "Unsupported platform for ripgrep download: " + platformKey
                            + " (arch=" + System.getProperty("os.arch")
                            + ", os=" + System.getProperty("os.name") + ")");
        }
        String filename = "ripgrep-" + VERSION + "-" + platform.platform() + "." + platform.extension();
        String url = "https://github.com/BurntSushi/ripgrep/releases/download/"
                + VERSION + "/" + filename;
        log.info("RipgrepBin: downloading {} → {}", url, targetPath);
        Path archive = binDir.resolve(filename);
        try {
            byte[] body = downloadOnce(url);
            Files.write(archive, body);
        } catch (RipgrepUnavailableException e) {
            throw e;
        } catch (Exception e) {
            throw new RipgrepUnavailableException("Download failed: " + url, e);
        }
        try {
            if ("tar.gz".equals(platform.extension())) {
                extractTarGz(archive, binDir);
            } else {
                extractZip(archive, binDir);
            }
            if (!Files.isRegularFile(targetPath)) {
                throw new RipgrepUnavailableException(
                        "rg binary not found after extraction: " + targetPath);
            }
            if (!isWindows()) {
                makeExecutable(targetPath);
            }
            log.info("RipgrepBin: rg extracted to {}", targetPath);
            return targetPath;
        } catch (RipgrepUnavailableException e) {
            throw e;
        } catch (Exception e) {
            throw new RipgrepUnavailableException("Extraction failed: " + archive, e);
        } finally {
            try {
                Files.deleteIfExists(archive);
            } catch (IOException ignored) {
            }
        }
    }

    private static byte[] downloadOnce(String url) {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(DOWNLOAD_TIMEOUT_MS))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofMillis(DOWNLOAD_TIMEOUT_MS))
                    .GET().build();
            HttpResponse<byte[]> resp = client.send(req, HttpResponse.BodyHandlers.ofByteArray());
            if (resp.statusCode() != 200) {
                throw new RipgrepUnavailableException(
                        "Download failed: HTTP " + resp.statusCode() + " for " + url);
            }
            return resp.body();
        } catch (RipgrepUnavailableException e) {
            throw e;
        } catch (Exception e) {
            throw new RipgrepUnavailableException("Download error: " + url + " — " + e.getMessage(), e);
        }
    }

    /** tar.gz 解压：用系统 tar 命令（macOS/linux 均自带），strip-components=1 只取 rg。 */
    private static void extractTarGz(Path archive, Path binDir) throws IOException, InterruptedException {
        // macOS bsdtar 与 Linux GNU tar 通配参数不同，分别追加
        java.util.List<String> args = new java.util.ArrayList<>(java.util.List.of(
                "tar", "-xzf", archive.toString(), "--strip-components=1"));
        if (isMac()) {
            args.add("--include=*/rg");
        } else {
            // GNU tar 需 --wildcards 才支持通配，再传匹配模式
            args.add("--wildcards");
            args.add("*/rg");
        }
        ProcessBuilder pb = new ProcessBuilder(args);
        pb.directory(binDir.toFile());
        pb.redirectErrorStream(true);
        Process p = pb.start();
        // 必须 drain stdout 否则管道阻塞
        try (InputStream is = p.getInputStream()) {
            is.transferTo(java.io.OutputStream.nullOutputStream());
        }
        int code = p.waitFor();
        if (code != 0) {
            throw new IOException("tar exited " + code);
        }
    }

    /** zip 解压：Windows 用 JDK java.util.zip 找 rg.exe。 */
    private static void extractZip(Path archive, Path binDir) throws IOException {
        Path rgExe = binDir.resolve("rg.exe");
        try (java.util.zip.ZipFile zf = new java.util.zip.ZipFile(archive.toFile())) {
            java.util.Enumeration<? extends java.util.zip.ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                java.util.zip.ZipEntry e = en.nextElement();
                if (e.getName().endsWith("rg.exe")) {
                    try (InputStream in = zf.getInputStream(e)) {
                        Files.copy(in, rgExe, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    }
                    return;
                }
            }
        }
        throw new IOException("rg.exe not found in zip: " + archive);
    }

    private static void makeExecutable(Path p) throws IOException {
        try {
            Set<PosixFilePermission> perms = PosixFilePermissions.fromString("rwxr-xr-x");
            Files.setPosixFilePermissions(p, perms);
        } catch (UnsupportedOperationException ignored) {
            // 非 POSIX 文件系统（如 Windows），跳过
        }
    }

    private static boolean isExecutable(Path p) {
        try {
            if (isWindows()) {
                return Files.isRegularFile(p);
            }
            return Files.isExecutable(p);
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }

    private static boolean isMac() {
        return System.getProperty("os.name", "").toLowerCase().contains("mac");
    }

    /** "{arch}-{os}" 简化键，匹配 PLATFORMS。 */
    private static String currentPlatformKey() {
        String arch = System.getProperty("os.arch", "").toLowerCase();
        String os = System.getProperty("os.name", "").toLowerCase();
        String archKey;
        if (arch.contains("aarch64") || arch.contains("arm64")) archKey = "aarch64";
        else if (arch.contains("x86_64") || arch.contains("amd64")) archKey = "x86_64";
        else archKey = arch;
        String osKey;
        if (os.contains("mac") || os.contains("darwin")) osKey = "mac";
        else if (os.contains("win")) osKey = "win";
        else if (os.contains("linux") || os.contains("nix")) osKey = "linux";
        else osKey = os;
        return archKey + "-" + osKey;
    }

    private record Platform(String platform, String extension) {}
}
