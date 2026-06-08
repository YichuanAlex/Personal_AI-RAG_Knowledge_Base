package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.model.Memory;

/**
    * 多模态搜索 — Phase 8-1
    * 图文混合检索：将附件描述融入搜索内容，向量拼接(文本+图片)
 */
public class MultimodalSearch {

    /** 拼接文本向量+图片向量 → 多模态联合向量 */
    public static float[] combineVectors(float[] textVec, float[] imageVec) {
        if (textVec == null) return new float[0];
        if (imageVec == null) return textVec;

        float[] combined = new float[textVec.length + imageVec.length];
        System.arraycopy(textVec, 0, combined, 0, textVec.length);
        System.arraycopy(imageVec, 0, combined, textVec.length, imageVec.length);
        return combined;
    }

    /** 将附件描述融入记忆内容(用于搜索时丰富匹配) */
    public static String enrichContent(Memory m) {
        if (m == null) return "";
        StringBuilder sb = new StringBuilder();
        if (m.getContent() != null) sb.append(m.getContent());

        if (m.getAttachments() != null) {
            for (MemoryAttachment att : m.getAttachments()) {
                if (att.getDescription() != null) {
                    sb.append(" | ").append(att.getDescription());
                }
            }
        }
        return sb.toString();
    }
}