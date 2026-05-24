package com.winning.ihs.agentrt.chat.model;

/**
 * Access record fields — mirrors TS session/prompt/one/AccessRecordFields.ts 1:1.
 *
 * TS AccessRecordFields defines the field types used in access records:
 * - allow/deny/ask rule field names (path, tool, command, etc.)
 *
 * Java adaptation: constants for field names.
 */
/** 访问记录字段常量 — 对应 TS AccessRecordFields.ts，定义权限记录的字段名称 */
public class AccessRecordFields {

    public static final String PATH = "path"; // 文件路径字段
    public static final String TOOL = "tool"; // 工具名称字段
    public static final String COMMAND = "command"; // 命令字段
    public static final String ACTION = "action"; // 操作类型字段
    public static final String READ = "read"; // 读取权限字段
    public static final String WRITE = "write"; // 写入权限字段
}