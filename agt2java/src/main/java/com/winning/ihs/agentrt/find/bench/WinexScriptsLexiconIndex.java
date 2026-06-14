package com.winning.ihs.agentrt.find.bench;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从 winex-scripts 源码索引 REST 路径 ↔ 中文业务语义。
 * <p>
 * 扫描 ApiPath* / api-config 等文件中的路径常量与行尾中文注释，
 * 在 catalog 描述含糊时补充 L2 同义词共现。
 */
public final class WinexScriptsLexiconIndex {

    private static final Pattern API_PATH = Pattern.compile(
            "['\"](?:/api/v1/|api/v1/)([a-z0-9_/]+)['\"]", Pattern.CASE_INSENSITIVE);
    private static final Pattern JS_ENTRY = Pattern.compile(
            "(\\w+)\\s*:\\s*['\"](?:/api/v1/|api/v1/)([a-z0-9_/]+)['\"]"
                    + "(?:\\s*,\\s*(?://\\s*([\\u4e00-\\u9fff][^\\n]{2,40}))?)?");
    private static final Pattern LINE_COMMENT = Pattern.compile("//\\s*([\\u4e00-\\u9fff][^\\n]{2,40})");
    private static final Pattern PATH_SEGMENT = Pattern.compile("[a-z][a-z0-9_]{2,}");

    private static final Set<String> SKIP_DIR = Set.of(
            "node_modules", ".git", "target", "dist", ".zread", ".idea", "build");
    private static final Set<String> STOP_CN = Set.of(
            "接口", "描述", "查询", "保存", "删除", "修改", "新增", "获取", "列表", "根据", "详情", "信息",
            "请在", "环境中使用", "接口地址", "已废弃", "组件弹出消息", "详细信息", "铜陵市第五人民医院");

    public record ScriptsLexicon(
            int sourceFiles,
            Map<String, Map<String, Integer>> phraseCooc,
            Map<String, Map<String, Integer>> termCooc) {}

    private WinexScriptsLexiconIndex() {}

    public static Path resolveDefaultRoot() {
        String env = System.getenv("WINEX_SCRIPTS_ROOT");
        if (env != null && !env.isBlank()) {
            return Path.of(env.trim());
        }
        String prop = System.getProperty("winex.scripts.root");
        if (prop != null && !prop.isBlank()) {
            return Path.of(prop.trim());
        }
        Path[] candidates = {
                Path.of("../../../bizcode/winex-scripts").normalize().toAbsolutePath(),
                Path.of("/Users/admin/Documents/bizcode/winex-scripts")
        };
        for (Path candidate : candidates) {
            if (Files.isDirectory(candidate)) {
                return candidate.normalize();
            }
        }
        return null;
    }

    public static ScriptsLexicon build(Path scriptsRoot) throws IOException {
        if (scriptsRoot == null || !Files.isDirectory(scriptsRoot)) {
            return new ScriptsLexicon(0, Map.of(), Map.of());
        }
        Map<String, Map<String, Integer>> phraseCooc = new HashMap<>();
        Map<String, Map<String, Integer>> termCooc = new HashMap<>();
        int[] files = {0};

        Files.walkFileTree(scriptsRoot, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                String name = dir.getFileName() != null ? dir.getFileName().toString() : "";
                if (SKIP_DIR.contains(name)) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                if (!isCandidateFile(file)) {
                    return FileVisitResult.CONTINUE;
                }
                String text = Files.readString(file, StandardCharsets.UTF_8);
                if (!text.contains("api/v1/")) {
                    return FileVisitResult.CONTINUE;
                }
                files[0]++;
                ingestFile(text, phraseCooc, termCooc);
                return FileVisitResult.CONTINUE;
            }
        });

        return new ScriptsLexicon(files[0], phraseCooc, termCooc);
    }

    static void mergeInto(Map<String, Map<String, Integer>> target,
                          Map<String, Map<String, Integer>> source,
                          int weight) {
        for (Map.Entry<String, Map<String, Integer>> entry : source.entrySet()) {
            Map<String, Integer> bucket = target.computeIfAbsent(entry.getKey(), k -> new HashMap<>());
            for (Map.Entry<String, Integer> co : entry.getValue().entrySet()) {
                bucket.merge(co.getKey(), co.getValue() * weight, Integer::sum);
            }
        }
    }

    private static boolean isCandidateFile(Path file) {
        String name = file.getFileName().toString();
        String path = file.toString().replace('\\', '/');
        if (name.endsWith(".js") && path.contains("api-config")) {
            return true;
        }
        if (!name.endsWith(".java")) {
            return false;
        }
        return name.contains("ApiPath") || name.contains("ApiConstant") || name.contains("ApiConst")
                || name.contains("GatewayApi");
    }

    private static void ingestFile(String text,
                                   Map<String, Map<String, Integer>> phraseCooc,
                                   Map<String, Map<String, Integer>> termCooc) {
        Matcher js = JS_ENTRY.matcher(text);
        while (js.find()) {
            String path = js.group(2);
            String comment = js.group(3);
            if (comment != null) {
                ingestPhrase(comment.trim(), path, phraseCooc, termCooc);
            }
        }

        for (String line : text.split("\\R")) {
            if (!line.contains("api/v1/")) {
                continue;
            }
            Matcher pathMatcher = API_PATH.matcher(line);
            if (!pathMatcher.find()) {
                continue;
            }
            String path = pathMatcher.group(1);
            Matcher commentMatcher = LINE_COMMENT.matcher(line);
            if (commentMatcher.find()) {
                ingestPhrase(commentMatcher.group(1).trim(), path, phraseCooc, termCooc);
            }
        }
    }

    private static void ingestPhrase(String phrase,
                                     String apiPath,
                                     Map<String, Map<String, Integer>> phraseCooc,
                                     Map<String, Map<String, Integer>> termCooc) {
        if (!isUsefulPhrase(phrase)) {
            return;
        }
        ListHolder segments = pathSegments(apiPath);
        if (segments.values.isEmpty()) {
            return;
        }
        bumpCooc(phraseCooc, phrase, segments.values);
        for (String term : chineseTerms(phrase)) {
            bumpCooc(termCooc, term, segments.values);
        }
    }

    private static Set<String> chineseTerms(String phrase) {
        Matcher m = Pattern.compile("[\\u4e00-\\u9fff]{2,8}").matcher(phrase);
        Set<String> terms = new HashSet<>();
        while (m.find()) {
            String term = m.group();
            if (isUsefulTerm(term)) {
                terms.add(term);
            }
        }
        return terms;
    }

    private static ListHolder pathSegments(String apiPath) {
        Set<String> segments = new HashSet<>();
        Matcher m = PATH_SEGMENT.matcher(apiPath.toLowerCase(Locale.ROOT));
        while (m.find()) {
            String seg = m.group();
            if (seg.length() >= 3 && !RestLexiconGenerator.isStopEnglish(seg)) {
                segments.add(seg);
            }
        }
        return new ListHolder(segments.stream().toList());
    }

    private static void bumpCooc(Map<String, Map<String, Integer>> cooc, String key, java.util.List<String> tokens) {
        Map<String, Integer> bucket = cooc.computeIfAbsent(key, k -> new HashMap<>());
        for (String token : tokens) {
            bucket.merge(token, 1, Integer::sum);
        }
    }

    private static boolean isUsefulPhrase(String phrase) {
        if (phrase == null || phrase.isBlank()) {
            return false;
        }
        if (STOP_CN.contains(phrase) || phrase.contains("对应表名")
                || phrase.contains("\n") || phrase.contains("\r")) {
            return false;
        }
        return phrase.length() >= 4 && phrase.length() <= 40
                && phrase.chars().anyMatch(ch -> ch >= 0x4E00 && ch <= 0x9FFF);
    }

    private static boolean isUsefulTerm(String term) {
        return term != null && !term.isBlank() && !STOP_CN.contains(term)
                && !term.startsWith("根据") && term.length() >= 2;
    }

    private record ListHolder(java.util.List<String> values) {}
}
