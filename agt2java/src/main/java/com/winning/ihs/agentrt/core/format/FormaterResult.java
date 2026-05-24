package com.winning.ihs.agentrt.core.format;


/**
 * 格式化器结果 — 对应 TS 端 agent/formater/FormaterResult.ts。
 * 包含格式化后的内容、是否变更和错误信息。
 */
public class FormaterResult {
    private String content;      // 格式化后的内容
    private boolean changed;     // 内容是否发生变更
    private String error;        // 错误信息


    public FormaterResult() { }


}