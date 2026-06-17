package com.winning.ihs.agentrt.tools.db;

import com.winning.ihs.agentrt.core.gurad.DbMDTurnGuard;

import java.util.List;
import java.util.regex.Pattern;

/**
 * 规则层检测「数据库元数据概览」类问题。
 * 命中后由 {@link DbMDTurnGuard} 服务端预调 db_schema，不依赖 LLM 选工具。
 */
public final class DbMetadataIntentDetector {

    private static final Pattern CONVERSATIONAL = Pattern.compile(
            "^(你好|您好|嗨|hi|hello|hey|谢谢|感谢|好的|ok|okay|嗯|行|收到|继续|知道了|明白了|没问题)[\\s!！。?？~～]*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final List<String> TABLE_COUNT_HINTS_ZH = List.of(
            "多少张表", "几张表", "有多少表", "表数量", "表总数", "总共多少表", "一共多少表", "数据库有多少表"
    );
    private static final List<String> TABLE_COUNT_HINTS_EN = List.of(
            "how many tables", "table count", "number of tables", "total tables"
    );

    private static final List<String> DOMAIN_HINTS_ZH = List.of(
            "有哪些域", "什么域", "域列表", "几个域", "多少域", "哪些域", "分几个域", "分布在哪些域"
    );
    private static final List<String> DOMAIN_HINTS_EN = List.of(
            "list domains", "how many domains", "which domains", "domain list"
    );

    private DbMetadataIntentDetector() {}

    public static DbMetadataIntent detect(String userText) {
        if (userText == null || userText.isBlank()) {
            return null;
        }
        String trimmed = userText.trim();
        if (CONVERSATIONAL.matcher(trimmed).matches()) {
            return null;
        }
        String lower = trimmed.toLowerCase();

        if (containsAny(lower, DOMAIN_HINTS_ZH) || containsAny(lower, DOMAIN_HINTS_EN)) {
            return DbMetadataIntent.DOMAIN_LIST;
        }
        if (containsAny(lower, TABLE_COUNT_HINTS_ZH) || containsAny(lower, TABLE_COUNT_HINTS_EN)) {
            return DbMetadataIntent.TABLE_COUNT;
        }
        if ((lower.contains("表") || lower.contains("table"))
                && (lower.contains("多少") || lower.contains("几个") || lower.contains("how many"))) {
            return DbMetadataIntent.TABLE_COUNT;
        }
        return null;
    }

    private static boolean containsAny(String lower, List<String> hints) {
        for (String hint : hints) {
            if (lower.contains(hint.toLowerCase())) {
                return true;
            }
        }
        return false;
    }
}
