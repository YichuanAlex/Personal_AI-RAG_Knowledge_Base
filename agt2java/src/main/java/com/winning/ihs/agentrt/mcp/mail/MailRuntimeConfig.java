package com.winning.ihs.agentrt.mcp.mail;

import java.util.Map;

/**
 * 内置 mail MCP 运行时配置 — 对应原 system_mail 的 email.yaml 单账号 schema，
 * 改为平铺环境变量，由 mcp.yaml environment + 会话覆盖注入。
 */
public record MailRuntimeConfig(
        String smtpHost,
        int smtpPort,
        boolean smtpSecure,
        String smtpUser,
        String smtpPassword,
        String smtpFrom,
        boolean tlsRejectUnauthorized,
        String imapHost,
        int imapPort,
        boolean imapSecure,
        String imapUser,
        String imapPassword,
        boolean debug
) {

    public static MailRuntimeConfig from(Map<String, String> env) {
        String smtpUser = first(env, "MAIL_SMTP_USER", "");
        return new MailRuntimeConfig(
                first(env, "MAIL_SMTP_HOST", "smtp.qq.com"),
                parseInt(first(env, "MAIL_SMTP_PORT", "465"), 465),
                parseBool(first(env, "MAIL_SMTP_SECURE", "true"), true),
                smtpUser,
                first(env, "MAIL_SMTP_PASSWORD", ""),
                first(env, "MAIL_SMTP_FROM", smtpUser),
                parseBool(first(env, "MAIL_TLS_REJECT_UNAUTHORIZED", "true"), true),
                first(env, "MAIL_IMAP_HOST", "imap.qq.com"),
                parseInt(first(env, "MAIL_IMAP_PORT", "993"), 993),
                parseBool(first(env, "MAIL_IMAP_SECURE", "true"), true),
                first(env, "MAIL_IMAP_USER", smtpUser),
                first(env, "MAIL_IMAP_PASSWORD", first(env, "MAIL_SMTP_PASSWORD", "")),
                parseBool(first(env, "MAIL_DEBUG", "false"), false)
        );
    }

    public boolean imapConfigured() {
        return !blank(imapHost) && !blank(imapUser) && !blank(imapPassword);
    }

    public boolean smtpConfigured() {
        return !blank(smtpHost) && !blank(smtpUser) && !blank(smtpPassword);
    }

    private static String first(Map<String, String> env, String key, String fallback) {
        String v = env != null ? env.get(key) : null;
        return v != null && !v.isBlank() ? v.trim() : fallback;
    }

    private static int parseInt(String s, int fallback) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private static boolean parseBool(String s, boolean fallback) {
        if (s == null || s.isBlank()) {
            return fallback;
        }
        return Boolean.parseBoolean(s.trim());
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
