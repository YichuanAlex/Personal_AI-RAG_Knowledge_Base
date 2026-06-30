package com.winning.ihs.agentrt.mcp.mail;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.activation.DataHandler;
import jakarta.activation.DataSource;
import jakarta.mail.Authenticator;
import jakarta.mail.Message;
import jakarta.mail.Multipart;
import jakarta.mail.PasswordAuthentication;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.internet.MimeUtility;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * 内置 mail MCP — SMTP 发信，支持 cc/bcc/附件（contentBase64）。
 * 对齐原 system_mail CLI 的 send-email.js 行为。
 */
@Component
public class MailSendTool {

    private static final ObjectMapper OM = new ObjectMapper();

    private final MailConfig cfg;

    public MailSendTool(MailConfig cfg) {
        this.cfg = cfg;
    }

    @McpTool(name = "mail_send",
            description = "通过 SMTP 发送邮件，支持 cc/bcc/附件。必填 to（多个用逗号分隔）、subject。" +
                    "可选 body（纯文本正文）、cc、bcc、attachments（JSON 字符串：" +
                    "[{\"filename\":\"x.pdf\",\"contentBase64\":\"...\"}]）。")
    public String sendEmail(
            @McpToolParam(description = "收件人，多个用逗号分隔", required = true) String to,
            @McpToolParam(description = "邮件主题", required = true) String subject,
            @McpToolParam(description = "正文（纯文本）", required = false) String body,
            @McpToolParam(description = "抄送，多个用逗号分隔", required = false) String cc,
            @McpToolParam(description = "密送，多个用逗号分隔", required = false) String bcc,
            @McpToolParam(description = "附件列表 JSON 字符串：[{filename, contentBase64}]",
                    required = false) String attachments
    ) {
        MailRuntimeConfig c = cfg.current();
        if (!c.smtpConfigured()) {
            return "[ERROR] SMTP 未配置：请在连接器填 MAIL_SMTP_HOST/MAIL_SMTP_USER/MAIL_SMTP_PASSWORD";
        }
        if (isBlank(to) || isBlank(subject)) {
            return "[ERROR] mail_send 需要 to 与 subject";
        }

        Properties props = new Properties();
        boolean useSsl = c.smtpSecure() && c.smtpPort() == 465;
        boolean useStarttls = c.smtpSecure() && !useSsl;
        props.put("mail.transport.protocol", "smtp");
        props.put("mail.smtp.host", c.smtpHost());
        props.put("mail.smtp.port", String.valueOf(c.smtpPort()));
        props.put("mail.smtp.auth", "true");
        if (useSsl) {
            props.put("mail.smtp.ssl.enable", "true");
            props.put("mail.smtp.socketFactory.port", String.valueOf(c.smtpPort()));
        }
        if (useStarttls) {
            props.put("mail.smtp.starttls.enable", "true");
        }
        if (!c.tlsRejectUnauthorized()) {
            props.put("mail.smtp.ssl.trust", "*");
            props.put("mail.smtp.ssl.checkserveridentity", "false");
        }
        props.put("mail.smtp.connectiontimeout", "30000");
        props.put("mail.smtp.timeout", "60000");
        props.put("mail.smtp.writetimeout", "60000");

        Session session = Session.getInstance(props, new Authenticator() {
            @Override
            protected PasswordAuthentication getPasswordAuthentication() {
                return new PasswordAuthentication(c.smtpUser(), c.smtpPassword());
            }
        });
        session.setDebug(c.debug());

        try {
            MimeMessage msg = new MimeMessage(session);
            msg.setFrom(new InternetAddress(c.smtpFrom()));
            msg.setRecipients(Message.RecipientType.TO, InternetAddress.parse(to));
            if (!isBlank(cc)) {
                msg.setRecipients(Message.RecipientType.CC, InternetAddress.parse(cc));
            }
            if (!isBlank(bcc)) {
                msg.setRecipients(Message.RecipientType.BCC, InternetAddress.parse(bcc));
            }
            msg.setSubject(subject, StandardCharsets.UTF_8.name());

            List<Map<String, Object>> atts = parseAttachments(attachments);
            String textBody = body == null ? "" : body;
            if (atts.isEmpty()) {
                msg.setText(textBody, StandardCharsets.UTF_8.name());
            } else {
                MimeMultipart mp = new MimeMultipart();
                MimeBodyPart textPart = new MimeBodyPart();
                textPart.setText(textBody, StandardCharsets.UTF_8.name());
                mp.addBodyPart(textPart);
                for (int i = 0; i < atts.size(); i++) {
                    Map<String, Object> att = atts.get(i);
                    String filename = String.valueOf(att.getOrDefault("filename", "attachment"));
                    String b64 = String.valueOf(att.getOrDefault("contentBase64", ""));
                    if (isBlank(b64)) {
                        return "[ERROR] 附件第 " + (i + 1) + " 项 (" + filename
                                + ") 需提供 contentBase64";
                    }
                    byte[] data;
                    try {
                        data = Base64.getDecoder().decode(b64);
                    } catch (IllegalArgumentException ex) {
                        return "[ERROR] 附件第 " + (i + 1) + " 项 contentBase64 不是合法 Base64";
                    }
                    MimeBodyPart part = new MimeBodyPart();
                    part.setDataHandler(new DataHandler(new ByteArrayDataSource(data, filename)));
                    part.setFileName(MimeUtility.encodeText(filename));
                    mp.addBodyPart(part);
                }
                msg.setContent(mp);
            }
            msg.setSentDate(new Date());

            Transport.send(msg);
            return "{\"to\":\"" + escape(to) + "\",\"subject\":\"" + escape(subject)
                    + "\",\"from\":\"" + escape(c.smtpFrom()) + "\",\"sent\":true}";
        } catch (Exception e) {
            return "[ERROR] 发送邮件失败: " + e.getMessage();
        }
    }

    private List<Map<String, Object>> parseAttachments(String json) {
        if (isBlank(json)) {
            return List.of();
        }
        try {
            return OM.readValue(json, new TypeReference<>() {
            });
        } catch (Exception e) {
            return List.of();
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static final class ByteArrayDataSource implements DataSource {
        private final byte[] data;
        private final String name;
        private final String contentType;

        ByteArrayDataSource(byte[] data, String name) {
            this.data = data;
            this.name = name;
            this.contentType = guessContentType(name);
        }

        @Override
        public InputStream getInputStream() {
            return new ByteArrayInputStream(data);
        }

        @Override
        public OutputStream getOutputStream() {
            throw new UnsupportedOperationException("read-only datasource");
        }

        @Override
        public String getContentType() {
            return contentType;
        }

        @Override
        public String getName() {
            return name;
        }

        private static String guessContentType(String n) {
            String lower = n.toLowerCase();
            if (lower.endsWith(".pdf")) {
                return "application/pdf";
            }
            if (lower.endsWith(".zip")) {
                return "application/zip";
            }
            if (lower.endsWith(".txt")) {
                return "text/plain";
            }
            if (lower.endsWith(".csv")) {
                return "text/csv";
            }
            if (lower.endsWith(".xlsx")) {
                return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            }
            if (lower.endsWith(".docx")) {
                return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            }
            if (lower.endsWith(".png")) {
                return "image/png";
            }
            if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
                return "image/jpeg";
            }
            return "application/octet-stream";
        }
    }
}
