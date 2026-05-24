package com.winning.ihs.agentrt.core.interact;

/**
 * 问题选项类型 — 对应 TS question/QuestionOption.ts 1:1。
 *
 * TS QuestionOption 定义问题提示中的可选项：
 * - label（1-5 个词，简短）
 * - description（选项说明）
 */
public class QuestionOption {
    private String label;                     // 选项标签（简短，1-5 个词）
    private String description;               // 选项说明

    /** 创建选项 — 对应 TS QuestionOption。 */
    public static QuestionOption of(String label, String description) {
        QuestionOption opt = new QuestionOption();
        opt.setLabel(label);
        opt.setDescription(description);
        return opt;
    }

    public QuestionOption() { }

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
}