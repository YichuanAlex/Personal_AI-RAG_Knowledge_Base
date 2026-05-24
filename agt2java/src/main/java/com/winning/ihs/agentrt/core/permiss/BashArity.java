package com.winning.ihs.agentrt.core.permiss;

/**
 * Bash 命令前缀 arity 字典 — 对应 TS 端 permiss/BashArity.ts。
 *
 * TS BashArity 限制 Bash 命令的参数数量，防止资源耗尽或危险操作。
 * 使用最长前缀匹配来确定命令的参数数量。
 *
 * Java 适配：纯静态方法，ARITY 字典手动初始化。
 */
public class BashArity {

    /** Bash 命令的最大参数数量 */
    public static final int MAX_ARGS = 100;

    /** 命令字符串的最大长度 */
    public static final int MAX_LENGTH = 10000;

    /**
     * 命令前缀 -> token 数量映射表（子命令计数）。
     * 最长匹配优先；标志不计入参数。
     * 对应 TS 端 BashArity.ARITY
     */
    public static final java.util.Map<String, Integer> ARITY = BashArityData.build();

    /**
     * 从 token 列表中查找最长匹配前缀，返回该前缀的参数切片。
     * 无匹配时返回第一个 token（长度1）；空输入返回空数组。
     * 对应 TS 端 BashArity.prefix()
     */
    public static String[] prefix(String[] tokens) {
        if (tokens == null || tokens.length == 0) return new String[0];  // 空输入返回空数组

        // 从最长前缀开始尝试匹配
        for (int len = tokens.length; len > 0; len--) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < len; i++) {
                if (i > 0) sb.append(" ");  // 拼接前缀，空格分隔
                sb.append(tokens[i]);
            }
            String prefix = sb.toString();
            Integer arity = ARITY.get(prefix);  // 在 ARITY 字典中查找匹配的前缀
            if (arity != null) {  // 找到匹配时返回参数切片
                String[] result = new String[Math.min(arity, tokens.length)];
                System.arraycopy(tokens, 0, result, 0, result.length);
                return result;
            }
        }

        return new String[]{ tokens[0] };
    }

    /** 检查命令是否在参数数量和长度限制内 */
    public static boolean isWithinLimits(String command) {
        if (command == null) return false;  // 空命令不在限制内
        if (command.length() > MAX_LENGTH) return false;  // 超过最大长度限制
        String[] parts = command.trim().split("\\s+");
        return parts.length <= MAX_ARGS;  // 超过最大参数数量限制
    }

    /** 获取命令的参数数量 */
    public static int getArgCount(String command) {
        if (command == null) return 0;  // 空命令返回0
        return command.trim().split("\\s+").length;  // 按空白拆分计算参数数量
    }
}