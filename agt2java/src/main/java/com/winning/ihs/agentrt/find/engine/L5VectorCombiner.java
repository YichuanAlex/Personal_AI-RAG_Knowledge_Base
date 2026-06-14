package com.winning.ihs.agentrt.find.engine;

/**
 * 向量拼接工具 — 提取自 memory/MultimodalSearch，属于 L5 合并阶段。
 * <p>
 * 将文本向量和图片向量拼接为多模态联合向量。
 */
public final class L5VectorCombiner {

    private L5VectorCombiner() {}

    /**
     * 拼接文本向量 + 图片向量。
     *
     * @param textVec  文本向量（不为 null）
     * @param imageVec 图片向量（可为 null，此时返回 textVec 副本）
     * @return 拼接后的联合向量
     */
    public static float[] combine(float[] textVec, float[] imageVec) {
        if (textVec == null) return new float[0];
        if (imageVec == null) {
            float[] copy = new float[textVec.length];
            System.arraycopy(textVec, 0, copy, 0, textVec.length);
            return copy;
        }

        float[] combined = new float[textVec.length + imageVec.length];
        System.arraycopy(textVec, 0, combined, 0, textVec.length);
        System.arraycopy(imageVec, 0, combined, textVec.length, imageVec.length);
        return combined;
    }

    /**
     * 将附件描述融入主文本（用于搜索时丰富匹配内容）。
     */
    public static String enrichContent(String mainText, String... attachmentDescriptions) {
        StringBuilder sb = new StringBuilder();
        if (mainText != null) sb.append(mainText);

        if (attachmentDescriptions != null) {
            for (String desc : attachmentDescriptions) {
                if (desc != null && !desc.isBlank()) {
                    sb.append(" | ").append(desc);
                }
            }
        }
        return sb.toString();
    }
}