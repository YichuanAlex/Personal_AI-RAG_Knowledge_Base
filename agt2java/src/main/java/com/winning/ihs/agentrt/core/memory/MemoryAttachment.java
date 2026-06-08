package com.winning.ihs.agentrt.core.memory;

import java.util.List;

/**
    * 记忆附件 — Phase 8-1 多模态记忆
    * 支持图片/文件/链接三种附件类型，每种附件含URL和描述
 */
public class MemoryAttachment {

    public enum AttachmentType {
        IMAGE, FILE, LINK
    }

    private final AttachmentType type;
    private final String url;
    private final String description;

    private MemoryAttachment(AttachmentType type, String url, String description) {
        this.type = type;
        this.url = url;
        this.description = description;
    }

    public static MemoryAttachment image(String url, String description) {
        return new MemoryAttachment(AttachmentType.IMAGE, url, description);
    }

    public static MemoryAttachment file(String url, String description) {
        return new MemoryAttachment(AttachmentType.FILE, url, description);
    }

    public static MemoryAttachment link(String url, String description) {
        return new MemoryAttachment(AttachmentType.LINK, url, description);
    }

    /** 从URL自动推断附件类型 */
    public static MemoryAttachment auto(String url, String description) {
        if (url == null) return file(url, description);
        String lower = url.toLowerCase();
        if (lower.startsWith("http://") || lower.startsWith("https://")) return link(url, description);
        if (lower.matches(".*\\.(png|jpg|jpeg|gif|svg|webp|bmp)$")) return image(url, description);
        return file(url, description);
    }

    /** 从URL推断描述(无指定描述时) */
    public static String inferDescription(String url) {
        if (url == null) return "unknown file";
        String lower = url.toLowerCase();
        if (lower.startsWith("http://") || lower.startsWith("https://")) return "external reference: " + url;
        if (lower.matches(".*\\.(png|jpg|jpeg|gif|svg|webp|bmp)$")) return "screenshot/image: " + url;
        if (lower.matches(".*\\.pdf$")) return "document (PDF): " + url;
        if (lower.matches(".*\\.(md|txt|doc|docx)$")) return "document: " + url;
        return "file: " + url;
    }

    public AttachmentType getType() { return type; }
    public String getUrl() { return url; }
    public String getDescription() { return description; }
}