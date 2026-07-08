package com.winning.ihs.agentrt.rag.golden;

public class ScoringUtils {

    private ScoringUtils() {}

    /**
     * Normalize text for fair comparison (see §3.3):
     * 1. Strip markdown decoration (** ## etc)
     * 2. Collapse whitespace
     * 3. Normalize fullwidth/halfwidth CJK punctuation
     * 4. Trim
     */
    public static String normalizeText(String text) {
        if (text == null || text.isEmpty()) return "";
        String s = text;
        s = s.replace("\\n", " ").replace("\\t", " ");

        s = s.replaceAll("\\*\\*", "");
        s = s.replaceAll("#+\\s*", "");
        s = s.replaceAll("\\|", "");
        s = s.replaceAll("[_~`]", "");
        s = s.replaceAll("\\[([^]\\r\\n]*)\\]\\([^\\s\\r\\n)]*\\)", "$1");

        s = s.replaceAll("[\\u3000]", " ");
        s = s.replaceAll("\\s+", " ");

        s = fullwidthToHalfwidth(s);

        return s.trim();
    }

    static String fullwidthToHalfwidth(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            if (c >= 0xFF01 && c <= 0xFF5E) {
                sb.append((char) (c - 0xFEE0));
            } else if (c == 0x3000) {
                sb.append(' ');
            } else if (c == 0x3002) {
                sb.append('.');
            } else if (c == 0xFF0C) {
                sb.append(',');
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /**
     * Standard Levenshtein distance.
     * Returns 0 for identical strings.
     * For null inputs, treats them as empty strings.
     */
    public static int levenshtein(String a, String b) {
        String s1 = a != null ? a : "";
        String s2 = b != null ? b : "";
        int m = s1.length();
        int n = s2.length();

        int[][] dp = new int[m + 1][n + 1];
        for (int i = 0; i <= m; i++) dp[i][0] = i;
        for (int j = 0; j <= n; j++) dp[0][j] = j;

        for (int i = 1; i <= m; i++) {
            for (int j = 1; j <= n; j++) {
                int cost = s1.charAt(i - 1) == s2.charAt(j - 1) ? 0 : 1;
                dp[i][j] = Math.min(Math.min(
                        dp[i - 1][j] + 1,
                        dp[i][j - 1] + 1),
                        dp[i - 1][j - 1] + cost);
            }
        }
        return dp[m][n];
    }

    /**
     * Normalized Edit Distance (NED).
     * NED(pred, gt) = 1 - ED(pred, gt) / max(|pred|, |gt|)
     * <p>
     * Both strings are normalized via {@link #normalizeText} before comparison.
     * Returns 1.0 for identical strings after normalization.
     * Returns 0.0 when max length is 0 (both empty after normalization).
     */
    public static double ned(String predicted, String groundTruth) {
        String p = normalizeText(predicted);
        String g = normalizeText(groundTruth);
        int maxLen = Math.max(p.length(), g.length());
        if (maxLen == 0) return 1.0;
        int ed = levenshtein(p, g);
        return 1.0 - (double) ed / maxLen;
    }
}
