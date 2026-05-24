package com.winning.ihs.agentrt.core.format;

import java.util.List;

/**
 * 格式化器配置 — 对应 TS 端 agent/formater/FormaterConfig.ts。
 * 定义格式化命令的语言、命令和参数。
 */
public class FormaterConfig {
    private String language;       // 目标语言
    private String command;        // 格式化命令
    private List<String> args;     // 命令参数列表


    public FormaterConfig() { }


}