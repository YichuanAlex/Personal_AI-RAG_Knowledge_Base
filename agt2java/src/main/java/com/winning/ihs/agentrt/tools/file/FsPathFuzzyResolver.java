package com.winning.ihs.agentrt.tools.file;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 当 LLM 传入的路径与磁盘文件名存在引号/标点变体时，尝试在同目录内解析到唯一真实文件。
 */
final class FsPathFuzzyResolver {

    private static final Pattern NUMERIC_PREFIX = Pattern.compile("^(\\d+_)");

    private FsPathFuzzyResolver() {}

    static Path resolveExistingFile(Path resolved) throws IOException {
        if (Files.isRegularFile(resolved)) {
            return resolved;
        }
        Path parent = resolved.getParent();
        if (parent == null || !Files.isDirectory(parent)) {
            return resolved;
        }
        String requested = resolved.getFileName().toString();
        Path normalizedMatch = findUniqueNormalizedMatch(parent, requested);
        if (normalizedMatch != null) {
            return normalizedMatch;
        }
        Path prefixMatch = findUniqueNumericPrefixMatch(parent, requested);
        if (prefixMatch != null) {
            return prefixMatch;
        }
        return resolved;
    }

    private static Path findUniqueNormalizedMatch(Path parent, String requested) throws IOException {
        String normalizedRequested = normalizeForComparison(requested);
        Path match = null;
        int count = 0;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(parent)) {
            for (Path entry : stream) {
                if (!Files.isRegularFile(entry)) {
                    continue;
                }
                String name = entry.getFileName().toString();
                if (!normalizeForComparison(name).equals(normalizedRequested)) {
                    continue;
                }
                count++;
                match = entry;
                if (count > 1) {
                    return null;
                }
            }
        }
        return count == 1 ? match : null;
    }

    private static Path findUniqueNumericPrefixMatch(Path parent, String requested) throws IOException {
        Matcher matcher = NUMERIC_PREFIX.matcher(requested);
        if (!matcher.find()) {
            return null;
        }
        String prefix = matcher.group(1);
        List<Path> matches = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(parent, prefix + "*")) {
            for (Path entry : stream) {
                if (Files.isRegularFile(entry)) {
                    matches.add(entry);
                }
            }
        }
        return matches.size() == 1 ? matches.get(0) : null;
    }

    static String normalizeForComparison(String filename) {
        int dot = filename.lastIndexOf('.');
        String base = dot > 0 ? filename.substring(0, dot) : filename;
        String ext = dot > 0 ? filename.substring(dot).toLowerCase() : "";

        StringBuilder sb = new StringBuilder(base.length());
        for (int i = 0; i < base.length(); ) {
            int cp = base.codePointAt(i);
            i += Character.charCount(cp);
            if (isQuote(cp)) {
                continue;
            }
            if (cp == '?' || cp == '\uFF1F') {
                sb.append('?');
                continue;
            }
            sb.appendCodePoint(cp);
        }
        while (!sb.isEmpty() && sb.charAt(sb.length() - 1) == '?') {
            sb.setLength(sb.length() - 1);
        }
        return sb + ext;
    }

    private static boolean isQuote(int cp) {
        return cp == '"'
                || cp == '\u201C'
                || cp == '\u201D'
                || cp == '\u2018'
                || cp == '\u2019'
                || cp == '\uFF02';
    }
}
