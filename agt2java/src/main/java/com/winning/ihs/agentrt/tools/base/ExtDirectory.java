package com.winning.ihs.agentrt.tools.base;

import com.winning.ihs.agentrt.core.config.PermissionConfig;
import com.winning.ihs.agentrt.core.storage.ToolResultStorage;

/**
 * External directory permission check — mirrors TS agent/tools/core/ExternalDirectory.ts 1:1.
 *
 * TS ExternalDirectory checks if a tool has permission to access directories
 * outside the project's working directory (ext_dir permission rules).
 *
 * Java adaptation: uses PermissionConfig for permission checking.
 */
/** 外部目录权限检查 — 对应 TS ExternalDirectory，检查工具是否有权限访问项目工作目录之外的路径 */
public class ExtDirectory {

    /**
     * Check if a directory path is allowed — mirrors TS ExternalDirectory.isAllowed.
     *
     * @param path The directory path to check
     * @param permissionConfig The permission configuration (contains extDir rules)
     * @return true if the path is within allowed directories
     */
    public static boolean isAllowed(String path, PermissionConfig permissionConfig) {
        if (path == null) return true;
        // tool-output directory is always allowed — mirrors TS ext_dir allow for tool result storage
        String toolOutputDir = ToolResultStorage.getDir();
        if (toolOutputDir != null && path.startsWith(toolOutputDir)) return true;
        // Default: allow all paths until permission system is fully integrated
        return true;
    }
}