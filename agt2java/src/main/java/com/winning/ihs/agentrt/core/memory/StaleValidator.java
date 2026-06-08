package com.winning.ihs.agentrt.core.memory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
    * 陈旧校验器 — Phase 3-2基础 + Phase 7-1完善
    * 检查：文件存在 → age时效 → grep代码引用 → URL格式 → 综合校验
    * 输出标注格式：`[记忆: {type} | 更新: {age}天前 | 置信度: {confidence}]`
 */
public class StaleValidator {

    private static final int STALE_THRESHOLD_DAYS = 30;

    // ── 基础检查(Phase 3-2) ──

    public static StaleCheckResult checkPath(String filePath) {
        if (filePath == null || filePath.isBlank()) {
            return new StaleCheckResult(true, "file path is null", 0);
        }
        if (!Files.exists(Path.of(filePath))) {
            return new StaleCheckResult(true, "file not found: " + filePath, 0);
        }
        return new StaleCheckResult(false, "file exists", 0);
    }

    public static StaleCheckResult checkAge(long updatedAt) {
        long ageMillis = System.currentTimeMillis() - updatedAt;
        long ageDays = ageMillis / (24 * 60 * 60 * 1000);
        boolean stale = ageDays >= STALE_THRESHOLD_DAYS;
        String reason = stale ? "updated " + ageDays + " days ago (>= " + STALE_THRESHOLD_DAYS + " threshold)" : "recently updated (" + ageDays + " days)";
        return new StaleCheckResult(stale, reason, ageDays);
    }

    public static String formatAnnotation(String type, String ageDays, double confidence) {
        int age = Integer.parseInt(ageDays);
        boolean stale = age >= STALE_THRESHOLD_DAYS;
        String prefix = stale ? "[⚠️ 记忆" : "[记忆";
        return prefix + ": " + type + " | 更新: " + ageDays + "天前 | 置信度: " + String.format("%.2f", confidence) + "]";
    }

    // ── Phase 7-1 增强检查 ──

    /** grep检查：在文件中搜索pattern是否存在 */
    public static GrepResult checkGrep(String filePath, String pattern) {
        if (filePath == null || filePath.isBlank()) {
            return new GrepResult(false, true, "file path is null");
        }
        if (pattern == null || pattern.isEmpty()) {
            return new GrepResult(false, false, "no pattern to check");
        }
        if (!Files.exists(Path.of(filePath))) {
            return new GrepResult(false, true, "file not found: " + filePath);
        }
        try {
            String content = Files.readString(Path.of(filePath));
            boolean found = content.contains(pattern);
            String reason = found ? "pattern found" : "pattern not found: " + pattern;
            return new GrepResult(found, !found, reason);
        } catch (Exception e) {
            return new GrepResult(false, true, "cannot read file: " + e.getMessage());
        }
    }

    /** URL格式检查(不实际发请求，仅验证格式) */
    public static UrlResult checkUrlFormat(String url) {
        if (url == null || url.isEmpty()) {
            return new UrlResult(false, true, "URL is null");
        }
        String lower = url.toLowerCase();
        boolean validFormat = lower.startsWith("http://") || lower.startsWith("https://")
            || lower.startsWith("ftp://") || lower.startsWith("ftps://");
        if (!validFormat) {
            return new UrlResult(false, true, "invalid URL format: " + url);
        }
        return new UrlResult(true, false, "valid URL format");
    }

    /** 综合校验：组合path+age+grep+url */
    public static ValidationResult validate(String filePath, long updatedAt, String grepPattern, String url) {
        List<CheckDetail> checks = new ArrayList<>();
        List<String> staleReasons = new ArrayList<>();

        // path检查
        if (filePath != null) {
            StaleCheckResult pathResult = checkPath(filePath);
            checks.add(new CheckDetail("path", pathResult.isStale(), pathResult.getReason()));
            if (pathResult.isStale()) staleReasons.add("PATH_STALE: " + pathResult.getReason());
        }

        // age检查
        if (updatedAt > 0) {
            StaleCheckResult ageResult = checkAge(updatedAt);
            checks.add(new CheckDetail("age", ageResult.isStale(), ageResult.getReason()));
            if (ageResult.isStale()) staleReasons.add("AGE_STALE: " + ageResult.getReason());
        }

        // grep检查
        if (grepPattern != null) {
            GrepResult grepResult = checkGrep(filePath, grepPattern);
            checks.add(new CheckDetail("grep", grepResult.isStale(), grepResult.getReason()));
            if (grepResult.isStale()) staleReasons.add("GREP_STALE: " + grepResult.getReason());
        }

        // URL检查
        if (url != null) {
            UrlResult urlResult = checkUrlFormat(url);
            checks.add(new CheckDetail("url", urlResult.isStale(), urlResult.getReason()));
            if (urlResult.isStale()) staleReasons.add("URL_STALE: " + urlResult.getReason());
        }

        boolean isStale = !staleReasons.isEmpty();
        return new ValidationResult(isStale, checks, staleReasons);
    }

    /** 全量标注：综合校验结果 + type + age + confidence */
    public static String formatFullAnnotation(String type, String ageDays, double confidence,
                                               ValidationResult validation) {
        int age = Integer.parseInt(ageDays);
        boolean stale = age >= STALE_THRESHOLD_DAYS || validation.isStale();
        String prefix = stale ? "[⚠️ 记忆" : "[记忆";
        StringBuilder sb = new StringBuilder();
        sb.append(prefix).append(": ").append(type)
          .append(" | 更新: ").append(ageDays).append("天前")
          .append(" | 置信度: ").append(String.format("%.2f", confidence));

        // 添加校验详情(仅显示stale的)
        for (String reason : validation.getStaleReasons()) {
            sb.append(" | ").append(reason);
        }
        sb.append("]");
        return sb.toString();
    }

    // ── Inner Classes ──

    public static class StaleCheckResult {
        private final boolean stale;
        private final String reason;
        private final long ageDays;

        public StaleCheckResult(boolean stale, String reason, long ageDays) {
            this.stale = stale;
            this.reason = reason;
            this.ageDays = ageDays;
        }

        public boolean isStale() { return stale; }
        public String getReason() { return reason; }
        public long getAgeDays() { return ageDays; }
    }

    /** grep检查结果(Phase 7-1新增) */
    public static class GrepResult {
        private final boolean found;
        private final boolean stale;
        private final String reason;

        public GrepResult(boolean found, boolean stale, String reason) {
            this.found = found;
            this.stale = stale;
            this.reason = reason;
        }

        public boolean isFound() { return found; }
        public boolean isStale() { return stale; }
        public String getReason() { return reason; }
    }

    /** URL格式检查结果(Phase 7-1新增) */
    public static class UrlResult {
        private final boolean validFormat;
        private final boolean stale;
        private final String reason;

        public UrlResult(boolean validFormat, boolean stale, String reason) {
            this.validFormat = validFormat;
            this.stale = stale;
            this.reason = reason;
        }

        public boolean isValidFormat() { return validFormat; }
        public boolean isStale() { return stale; }
        public String getReason() { return reason; }
    }

    /** 单项检查详情 */
    public static class CheckDetail {
        private final String checkType;
        private final boolean stale;
        private final String reason;

        public CheckDetail(String checkType, boolean stale, String reason) {
            this.checkType = checkType;
            this.stale = stale;
            this.reason = reason;
        }

        public String getCheckType() { return checkType; }
        public boolean isStale() { return stale; }
        public String getReason() { return reason; }
    }

    /** 综合校验结果(Phase 7-1新增) */
    public static class ValidationResult {
        private final boolean stale;
        private final List<CheckDetail> checks;
        private final List<String> staleReasons;

        public ValidationResult(boolean stale, List<CheckDetail> checks, List<String> staleReasons) {
            this.stale = stale;
            this.checks = checks;
            this.staleReasons = staleReasons;
        }

        public boolean isStale() { return stale; }
        public List<CheckDetail> getChecks() { return checks; }
        public List<String> getStaleReasons() { return staleReasons; }
    }
}