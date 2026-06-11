package com.winning.ihs.agentrt.core.config;

import java.util.LinkedHashMap;
import java.util.Map;

/** 工具开关配置 — 镜像 TS ConfigInfoTools */
public class ToolsConfig {
    private Map<String, Boolean> flags = new LinkedHashMap<>();

    public Map<String, Boolean> getFlags() { return flags; }

    /** 检查指定工具是否被禁用 */
    public boolean isDisabled(String toolKey) {
        return Boolean.FALSE.equals(flags.get(toolKey));
    }

    /** 检查指定工具是否启用（不存在或不等于 false 视为启用） */
    public boolean isEnabled(String toolKey) {
        return !isDisabled(toolKey);
    }
}