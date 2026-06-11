package com.winning.ihs.agentrt.base.utils;

import java.util.Map;

/**
 * 终端颜色与十六进制颜色轻量转换工具 — 对齐 TS base/util/Color.ts 1:1。
 *
 * 提供：
 * - isValidHex(hex)：验证 #RRGGBB 格式
 * - hexToRgb(hex)：将十六进制转为 RGB 分量
 * - hexToAnsiBold(hex)：生成 24 位前景色 + 加粗 ANSI 转义序列
 *
 * Java 适配：静态方法，无 DI，无 Spring 注解。
 */
public class Color {

    private Color() {} // 禁止实例化

    /** 验证十六进制字符串是否为有效的 #RRGGBB 格式 — 对齐 TS Color.isValidHex() */
    public static boolean isValidHex(String hex) {
        if (hex == null || hex.isEmpty()) return false;
        return hex.matches("^#[0-9a-fA-F]{6}$");
    }

    /** 将 #RRGGBB 解析为 RGB 分量数组 — 对齐 TS Color.hexToRgb()。假定 hex 已通过验证。 */
    public static int[] hexToRgb(String hex) {
        int r = Integer.parseInt(hex.substring(1, 3), 16);
        int g = Integer.parseInt(hex.substring(3, 5), 16);
        int b = Integer.parseInt(hex.substring(5, 7), 16);
        return new int[]{r, g, b};
    }

    /** 生成 24 位前景色 + 加粗 ANSI 转义序列 — 对齐 TS Color.hexToAnsiBold()。无效 hex 返回 null。 */
    public static String hexToAnsiBold(String hex) {
        if (!isValidHex(hex)) return null;
        int[] rgb = hexToRgb(hex);
        return "\u001b[38;2;" + rgb[0] + ";" + rgb[1] + ";" + rgb[2] + "m\u001b[1m";
    }
}