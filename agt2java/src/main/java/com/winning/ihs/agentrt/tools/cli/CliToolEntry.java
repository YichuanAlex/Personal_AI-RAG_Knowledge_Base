package com.winning.ihs.agentrt.tools.cli;

import java.nio.file.Path;
import java.util.List;

/**
    * 数字空间扫描得到的可注册工具条目（CLI 子命令或本地脚本）
 */
public record CliToolEntry(
        String exposeAs,
        String packageCode,
        String toolCode,
        String displayName,
        String description,
        String permission,
        String inputSchemaJson,
        Path packageDir,
        String entryPoint,
        List<String> runCommandTemplate,
        CliToolRuntimeKind runtimeKind,
        String scriptRelativePath,
        long timeoutMs,
        String sourceId,
        int priority) {

    public boolean isWrite() {
        return "W".equalsIgnoreCase(permission);
    }
}
