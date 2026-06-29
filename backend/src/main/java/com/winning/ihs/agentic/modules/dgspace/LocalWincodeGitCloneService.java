package com.winning.ihs.agentic.modules.dgspace;

import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.DosFileAttributes;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;

/** 从 WinCode TFS/Git 克隆技能到临时目录（纯本地，不写库）。 */
@Service
public class LocalWincodeGitCloneService {

    private final Path tempRoot = Path.of("tmp", "wincode-local").toAbsolutePath().normalize();

    public Path cloneToTemp(String remoteUrl, String branch, String pat) throws IOException {
        String normalizedUrl = remoteUrl == null ? "" : remoteUrl.trim();
        if (normalizedUrl.isBlank()) {
            throw new IOException("remoteUrl 不能为空");
        }
        Path tempClone = tempRoot.resolve("clone-" + System.nanoTime());
        IOException lastError = null;
        Files.createDirectories(tempRoot);
        for (String candidateBranch : branchCandidates(branch)) {
            deleteRecursively(tempClone);
            try {
                cloneOnce(normalizedUrl, candidateBranch, pat, tempClone);
                return resolvePackageRoot(tempClone);
            } catch (IOException error) {
                lastError = error;
            }
        }
        throw lastError != null ? lastError : new IOException("克隆 WinCode 技能仓库失败");
    }

    public void deployTo(Path sourceRoot, Path targetDir) throws IOException {
        if (targetDir.getParent() != null) {
            Files.createDirectories(targetDir.getParent());
        }
        if (Files.isDirectory(targetDir)) {
            deleteRecursively(targetDir);
        }
        copyDirectoryContents(sourceRoot, targetDir);
    }

    public void deleteTemp(Path dir) {
        if (dir != null) {
            try {
                deleteRecursively(dir);
            } catch (IOException ignored) {
            }
        }
    }

    private void cloneOnce(String remoteUrl, String branch, String pat, Path tempClone) throws IOException {
        List<String> args = new ArrayList<>();
        args.add("clone");
        args.add("--depth");
        args.add("1");
        if (branch != null && !branch.isBlank()) {
            args.add("-b");
            args.add(branch);
        }
        args.add(embedPat(remoteUrl, pat));
        args.add(tempClone.toString());
        runGit(args, pat);
    }

    private static List<String> branchCandidates(String branch) {
        String normalized = branch == null || branch.isBlank() ? "master" : branch.trim();
        LinkedHashSet<String> candidates = new LinkedHashSet<>();
        candidates.add(normalized);
        if ("master".equalsIgnoreCase(normalized)) {
            candidates.add("main");
        } else if ("main".equalsIgnoreCase(normalized)) {
            candidates.add("master");
        }
        candidates.add("");
        return new ArrayList<>(candidates);
    }

    private static Path resolvePackageRoot(Path root) throws IOException {
        Path skillMd = findFirst(root, "SKILL.md");
        if (skillMd != null && skillMd.getParent() != null) {
            return skillMd.getParent();
        }
        try (var stream = Files.list(root)) {
            List<Path> children = stream.toList();
            if (children.size() == 1 && Files.isDirectory(children.get(0))) {
                return children.get(0);
            }
        }
        return root;
    }

    private static Path findFirst(Path root, String fileName) throws IOException {
        if (!Files.isDirectory(root)) {
            return null;
        }
        try (var stream = Files.walk(root)) {
            return stream.filter(Files::isRegularFile)
                    .filter(p -> fileName.equals(p.getFileName().toString()))
                    .findFirst()
                    .orElse(null);
        }
    }

    private void copyDirectoryContents(Path sourceDir, Path targetDir) throws IOException {
        Files.createDirectories(targetDir);
        try (var stream = Files.walk(sourceDir)) {
            for (Path path : stream.sorted().toList()) {
                Path relative = sourceDir.relativize(path);
                if (relative.toString().isBlank()) {
                    continue;
                }
                if (relative.getNameCount() > 0 && ".git".equals(relative.getName(0).toString())) {
                    continue;
                }
                Path target = targetDir.resolve(relative.toString());
                if (Files.isDirectory(path)) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    clearReadOnlyIfNeeded(target);
                    Files.copy(path, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private void runGit(List<String> args, String pat) throws IOException {
        List<String> command = new ArrayList<>();
        command.add("git");
        if (pat != null && !pat.isBlank()) {
            String basic = Base64.getEncoder().encodeToString((":" + pat.trim()).getBytes(StandardCharsets.UTF_8));
            command.add("-c");
            command.add("http.extraHeader=Authorization: Basic " + basic);
        }
        command.addAll(args);
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.directory(tempRoot.toFile());
        builder.redirectErrorStream(true);
        try {
            Process process = builder.start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int code = process.waitFor();
            if (code != 0) {
                throw new IOException(output.isBlank() ? ("git 命令失败，退出码 " + code) : output.trim());
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IOException("git 命令被中断", error);
        }
    }

    private static String embedPat(String remoteUrl, String pat) {
        if (pat == null || pat.isBlank()) {
            return remoteUrl;
        }
        try {
            URI uri = URI.create(remoteUrl.trim());
            String scheme = uri.getScheme();
            if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) {
                return remoteUrl;
            }
            if (uri.getUserInfo() != null && !uri.getUserInfo().isBlank()) {
                return remoteUrl;
            }
            String encodedPat = URLEncoder.encode(pat.trim(), StandardCharsets.UTF_8);
            return new URI(
                    scheme,
                    ":" + encodedPat,
                    uri.getHost(),
                    uri.getPort(),
                    uri.getPath(),
                    uri.getQuery(),
                    uri.getFragment()
            ).toString();
        } catch (URISyntaxException error) {
            return remoteUrl;
        }
    }

    private static void deleteRecursively(Path path) throws IOException {
        if (!Files.exists(path)) {
            return;
        }
        try (var stream = Files.walk(path)) {
            for (Path current : stream.sorted(Comparator.reverseOrder()).toList()) {
                clearReadOnlyIfNeeded(current);
                Files.deleteIfExists(current);
            }
        }
    }

    private static void clearReadOnlyIfNeeded(Path path) throws IOException {
        if (!Files.exists(path)) {
            return;
        }
        try {
            DosFileAttributes attrs = Files.readAttributes(path, DosFileAttributes.class);
            if (attrs.isReadOnly()) {
                Files.setAttribute(path, "dos:readonly", false);
            }
        } catch (UnsupportedOperationException ignored) {
        }
    }
}
