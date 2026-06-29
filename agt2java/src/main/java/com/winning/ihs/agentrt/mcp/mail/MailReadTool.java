package com.winning.ihs.agentrt.mcp.mail;

import jakarta.mail.Address;
import jakarta.mail.BodyPart;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.internet.InternetAddress;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.text.SimpleDateFormat;
import java.util.Properties;

/**
 * 内置 mail MCP — IMAP 读取最近邮件摘要。
 * 对齐原 system_mail CLI 的 read-email.js 行为：返回格式化文本（[n] 发件人 | 主题 | 日期 + 摘要）。
 */
@Component
public class MailReadTool {

    private final MailConfig cfg;

    public MailReadTool(MailConfig cfg) {
        this.cfg = cfg;
    }

    @McpTool(name = "mail_read",
            description = "通过 IMAP 拉取邮箱最近邮件摘要（发件人/主题/日期/正文前 200 字）。" +
                    "可选 folder（默认 INBOX）、limit（1-50，默认 10，倒序取最新）。")
    public String readEmail(
            @McpToolParam(description = "邮箱文件夹，默认 INBOX", required = false) String folder,
            @McpToolParam(description = "拉取条数 1-50，默认 10", required = false) Integer limit
    ) {
        MailRuntimeConfig c = cfg.current();
        if (!c.imapConfigured()) {
            return "[ERROR] IMAP 未配置：请在连接器填 MAIL_IMAP_HOST/MAIL_IMAP_USER/MAIL_IMAP_PASSWORD";
        }
        String folderName = (folder == null || folder.isBlank()) ? "INBOX" : folder.trim();
        int n = (limit == null) ? 10 : Math.min(Math.max(limit, 1), 50);
        SimpleDateFormat dateFmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

        Properties props = new Properties();
        String proto = c.imapSecure() ? "imaps" : "imap";
        props.put("mail.store.protocol", proto);
        props.put(proto + ".host", c.imapHost());
        props.put(proto + ".port", String.valueOf(c.imapPort()));
        props.put(proto + ".connectiontimeout", "30000");
        props.put(proto + ".timeout", "60000");
        if (!c.tlsRejectUnauthorized()) {
            props.put(proto + ".ssl.trust", "*");
            props.put(proto + ".ssl.checkserveridentity", "false");
        }

        Session session = Session.getInstance(props);
        session.setDebug(c.debug());

        try (Store store = session.getStore(proto)) {
            store.connect(c.imapHost(), c.imapPort(), c.imapUser(), c.imapPassword());
            try (Folder f = store.getFolder(folderName)) {
                f.open(Folder.READ_ONLY);
                int total = f.getMessageCount();
                if (total == 0) {
                    return "暂无邮件";
                }
                int start = Math.max(1, total - n + 1);
                Message[] msgs = f.getMessages(start, total);
                StringBuilder sb = new StringBuilder();
                int idx = 1;
                for (int i = msgs.length - 1; i >= 0; i--) {
                    Message m = msgs[i];
                    String from = formatFrom(m.getFrom());
                    String subject = safe(m.getSubject());
                    String date = m.getSentDate() != null ? dateFmt.format(m.getSentDate()) : "";
                    sb.append("[").append(idx++).append("] 发件人: ").append(from)
                            .append(" | 主题: ").append(subject)
                            .append(" | 日期: ").append(date);
                    String snippet = bodySnippet(m);
                    if (snippet != null && !snippet.isBlank()) {
                        sb.append("\n  摘要: ").append(snippet);
                    }
                    if (idx <= msgs.length) {
                        sb.append("\n");
                    }
                }
                return sb.toString().trim();
            }
        } catch (Exception e) {
            return "[ERROR] 读取邮件失败: " + e.getMessage();
        }
    }

    private String formatFrom(Address[] from) {
        if (from == null || from.length == 0) {
            return "";
        }
        if (from[0] instanceof InternetAddress ia) {
            String addr = ia.getAddress();
            return (addr != null && !addr.isBlank()) ? addr : ia.getPersonal();
        }
        return from[0].toString();
    }

    private String safe(String s) {
        return s == null ? "" : s;
    }

    private String bodySnippet(Message m) {
        try {
            Object content = m.getContent();
            String text = extractText(content);
            if (text == null || text.isEmpty()) {
                return "";
            }
            String collapsed = text.replaceAll("\\s+", " ").trim();
            return collapsed.length() > 200 ? collapsed.substring(0, 200) : collapsed;
        } catch (Exception e) {
            return "";
        }
    }

    private String extractText(Object content) throws Exception {
        if (content == null) {
            return "";
        }
        if (content instanceof String s) {
            return s;
        }
        if (content instanceof Multipart mp) {
            for (int i = 0; i < mp.getCount(); i++) {
                BodyPart bp = mp.getBodyPart(i);
                String ct = bp.getContentType();
                if (ct != null && ct.toLowerCase().contains("text/plain")) {
                    Object inner = bp.getContent();
                    if (inner instanceof String s) {
                        return s;
                    }
                }
            }
            BodyPart bp = mp.getBodyPart(0);
            Object inner = bp.getContent();
            if (inner instanceof String s) {
                return s;
            }
            if (inner instanceof Multipart nested) {
                return extractText(nested);
            }
        }
        return "";
    }
}
