package com.winning.ihs.agentrt.chat.dispatch;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 模板处理器 — 处理命令模板中的占位符替换和 shell 段执行。
 *
 * 从 PromptCommand.java 提取：BASH_REGEX、ARGS_REGEX、PLACEHOLDER_REGEX、QUOTE_TRIM_REGEX、
 * parseArguments()、computeLastPlaceholderPosition()、replacePlaceholders()、replacePlaceholder()、
 * extractShellSegments()、replaceShellResults()、hints()、runShellSegment()。
 */
public class TemplateProcessor {

    /** 匹配 !`command` 语法 — 对应 TS bashRegex = /!`([^`]+)`/g */
    static final Pattern BASH_REGEX = Pattern.compile("!`([^`]+)`");

    /** 匹配 [Image N]、带引号字符串或非空序列作为参数 — 对应 TS argsRegex */
    static final Pattern ARGS_REGEX = Pattern.compile("(?:\\[Image\\s+\\d+\\]|\"[^\"]*\"|'[^']*'|[^\\s\"']+)");

    /** 匹配 $N 占位符 — 对应 TS placeholderRegex = /\\$(\\d+)/g */
    static final Pattern PLACEHOLDER_REGEX = Pattern.compile("\\$(\\d+)");

    /** 匹配首尾引号用于清理 — 对应 TS quoteTrimRegex = /^[\"']|[\"']$/g */
    static final Pattern QUOTE_TRIM_REGEX = Pattern.compile("^[\"']|[\"']$");

    // ===== 参数解析 =====

    /**
     * 将参数字符串解析为数组 — 对应 TS:
     * (raw ?? []).map(arg => arg.replace(quoteTrimRegex, ""))
     *
     * @param arguments 原始参数字符串（如 "commit \"fix bug\" main"）
     * @return 清理后的参数数组
     */
    static String[] parseArguments(String arguments) {
        if (arguments == null || arguments.trim().isEmpty()) {
            return new String[0];
        }
        Matcher matcher = ARGS_REGEX.matcher(arguments);
        List<String> result = new ArrayList<>();
        while (matcher.find()) {
            String arg = matcher.group();
            arg = QUOTE_TRIM_REGEX.matcher(arg).replaceAll("");
            result.add(arg);
        }
        return result.toArray(new String[0]);
    }

    // ===== 占位符替换 =====

    /**
     * 计算最高占位符位置 — 对应 TS:
     * for (const item of placeholderList) { const value = Number(item.slice(1)); if (value > last) last = value }
     *
     * @param template 模板字符串
     * @return 最高 $N 数字（无占位符时返回 0）
     */
    static int computeLastPlaceholderPosition(String template) {
        int last = 0;
        Matcher matcher = PLACEHOLDER_REGEX.matcher(template);
        while (matcher.find()) {
            String placeholder = matcher.group();
            int value = Integer.parseInt(placeholder.substring(1));
            if (value > last) last = value;
        }
        return last;
    }

    /**
     * 替换 $N 占位符为参数值 — 对应 TS PromptCommand.replacePlaceholder。
     *
     * - $1 → args[0], $2 → args[1], 以此类推
     * - 最后一个占位符（最高 N）使用剩余参数用空格连接
     * - 如果 argIndex >= args.length，返回空字符串
     *
     * @param args 解析后的参数
     * @param last 最高占位符编号
     * @param indexStr $ 后面的数字（如 "1" 对应 $1）
     * @return 替换字符串
     */
    static String replacePlaceholder(String[] args, int last, String indexStr) {
        int position = Integer.parseInt(indexStr);
        int argIndex = position - 1;
        if (argIndex >= args.length) return "";
        if (position == last) {
            StringBuilder sb = new StringBuilder();
            for (int i = argIndex; i < args.length; i++) {
                if (i > argIndex) sb.append(" ");
                sb.append(args[i]);
            }
            return sb.toString();
        }
        return args[argIndex];
    }

    /**
     * 替换模板中所有 $N 占位符 — 对应 TS:
     * template.replaceAll(placeholderRegex, (match, indexStr) => replacePlaceholder(args, last, match, indexStr))
     *
     * @param template 含 $N 占位符的模板字符串
     * @param args 解析后的参数
     * @param last 最高占位符位置
     * @return 替换后的模板
     */
    static String replacePlaceholders(String template, String[] args, int last) {
        Matcher matcher = PLACEHOLDER_REGEX.matcher(template);
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            String indexStr = matcher.group(1);
            String replacement = replacePlaceholder(args, last, indexStr);
            matcher.appendReplacement(sb, replacement);
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    // ===== Shell 段处理 =====

    /**
     * 从模板中提取 !`...` shell 段 — 对应 TS ConfigMarkdown.shell(template)。
     *
     * @param template 可能含 !`...` 段的模板字符串
     * @return shell 命令字符串列表
     */
    static List<String> extractShellSegments(String template) {
        List<String> segments = new ArrayList<>();
        Matcher matcher = BASH_REGEX.matcher(template);
        while (matcher.find()) {
            String cmd = matcher.group(1);
            if (cmd != null && !cmd.isEmpty()) {
                segments.add(cmd);
            }
        }
        return segments;
    }

    /**
     * 替换模板中的 !`...` shell 结果为执行输出 — 对应 TS:
     * template.replace(bashRegex, () => results[index++])
     *
     * @param template 含 !`...` 段的模板
     * @param results 各段的执行结果
     * @return 替换后的模板
     */
    static String replaceShellResults(String template, List<String> results) {
        Matcher matcher = BASH_REGEX.matcher(template);
        StringBuilder sb = new StringBuilder();
        int index = 0;
        while (matcher.find()) {
            String replacement = index < results.size() ? results.get(index) : "";
            matcher.appendReplacement(sb, replacement);
            index++;
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    /**
     * 执行单个 shell 段 (!`...`) — 对应 TS PromptCommand.runShellSegment。
     *
     * @param cmd shell 命令字符串
     * @return 命令输出，失败时返回错误消息
     */
    static String runShellSegment(String cmd) {
        try {
            return ShellRunner.run(cmd, null);
        } catch (Exception e) {
            return "Error executing command: " + e.getMessage();
        }
    }

    // ===== 提示提取 =====

    /**
     * 从模板中提取占位符提示 — 对应 TS Preset.hints(template)。
     *
     * @param template 模板字符串
     * @return 提示字符串列表（如 ["$1", "$2", "$ARGUMENTS"]）
     */
    public static List<String> hints(String template) {
        List<String> result = new ArrayList<>();
        java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        Matcher matcher = PLACEHOLDER_REGEX.matcher(template);
        while (matcher.find()) {
            seen.add(matcher.group());
        }
        seen.stream().sorted().forEach(result::add);
        if (template.contains("$ARGUMENTS")) {
            result.add("$ARGUMENTS");
        }
        return result;
    }
}