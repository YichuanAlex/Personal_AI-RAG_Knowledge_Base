package com.winning.ihs.agentrt.sess.content;

import java.util.ArrayList;
import java.util.List;

/**
 * Git path decoder — mirrors TS SessionSummary.unquoteGitPath.
 */
// Git 路径解码器，对应 TS 侧的 SessionSummary.unquoteGitPath，解码 Git 使用 C 风格八进制转义编码的特殊字符
public class GitPathDecoder {

    private GitPathDecoder() { /* utility class */ }

    /**
     * Unquote git-escaped file paths. Git encodes special characters using C-style octal escapes.
     */
    // 解码 Git 转义路径：去除引号，处理八进制转义序列和 C 风格转义字符
    public static String unquoteGitPath(String input) {
        if (input == null || input.isEmpty()) return input;

        String s = input;
        // 去除路径两端的双引号
        if (s.startsWith("\"") && s.endsWith("\"") && s.length() > 1) {
            s = s.substring(1, s.length() - 1);
        }

        StringBuilder result = new StringBuilder();
        // 收集八进制转义字节，用于还原 UTF-8 编码的非 ASCII 字符
        List<Byte> pendingOctalBytes = new ArrayList<>();

        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);

            if (c == '\\' && i + 1 < s.length()) {
                char next = s.charAt(i + 1);

                // 处理八进制转义序列（最多3位八进制数字）
                if (next >= '0' && next <= '7') {
                    int octalStart = i + 1;
                    int octalEnd = octalStart;
                    while (octalEnd < s.length() && octalEnd - octalStart < 3
                            && s.charAt(octalEnd) >= '0' && s.charAt(octalEnd) <= '7') {
                        octalEnd++;
                    }
                    String octalStr = s.substring(octalStart, octalEnd);
                    int byteValue = Integer.parseInt(octalStr, 8);
                    pendingOctalBytes.add((byte) byteValue);
                    i = octalEnd - 1;
                    continue;
                }

                // 处理 C 风格转义字符（\n、\r、\t 等）
                switch (next) {
                    case 'n':  result.append('\n'); i++; break;
                    case 'r':  result.append('\r'); i++; break;
                    case 't':  result.append('\t'); i++; break;
                    case 'b':  result.append('\b'); i++; break;
                    case 'f':  result.append('\f'); i++; break;
                    case 'v':  result.append(''); i++; break;
                    case '\\': result.append('\\'); i++; break;
                    case '"':  result.append('"'); i++; break;
                    default:   result.append(c); break;
                }
            } else {
                // 遇到非转义字符时，先将已收集的八进制字节按 UTF-8 解码再追加当前字符
                if (!pendingOctalBytes.isEmpty()) {
                    byte[] bytes = new byte[pendingOctalBytes.size()];
                    for (int j = 0; j < pendingOctalBytes.size(); j++) {
                        bytes[j] = pendingOctalBytes.get(j);
                    }
                    result.append(new String(bytes, java.nio.charset.StandardCharsets.UTF_8));
                    pendingOctalBytes.clear();
                }
                result.append(c);
            }
        }

        // 处理末尾剩余的八进制字节，按 UTF-8 解码后追加到结果
        if (!pendingOctalBytes.isEmpty()) {
            byte[] bytes = new byte[pendingOctalBytes.size()];
            for (int j = 0; j < pendingOctalBytes.size(); j++) {
                bytes[j] = pendingOctalBytes.get(j);
            }
            result.append(new String(bytes, java.nio.charset.StandardCharsets.UTF_8));
            pendingOctalBytes.clear();
        }

        return result.toString();
    }
}