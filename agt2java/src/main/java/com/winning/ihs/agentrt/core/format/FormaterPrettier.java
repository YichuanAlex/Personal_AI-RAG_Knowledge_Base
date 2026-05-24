package com.winning.ihs.agentrt.core.format;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;



import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Prettier 格式化器 — 对应 TS 端 agent/formater/FormaterPrettier.ts。
 * 通过 Prettier CLI 工具对代码内容进行格式化。
 */
public class FormaterPrettier {
    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(FormaterPrettier.class);

    /** 使用 Prettier 选项格式化内容 — 若 Prettier CLI 可用则执行格式化 */
    public String format(String content, Map<String, Object> options) {
        if (content == null || content.isEmpty()) return "";  // 空内容直接返回空字符串

        String parser = (String) options.getOrDefault("parser", "typescript");  // 默认使用 typescript 解析器

        try {
            // 将内容写入临时文件供 Prettier 读取
            Path tempFile = Files.createTempFile("prettier-input", ".tmp");
            Files.writeString(tempFile, content, StandardCharsets.UTF_8);

            // 构建并运行 Prettier CLI 命令
            ProcessBuilder pb = new ProcessBuilder(
                    "npx", "--yes", "prettier", "--stdin-filepath", "file." + getExtension(parser),  // 根据解析器推断文件扩展名
                    "--parser", parser  // 指定解析器类型
            );
            pb.redirectError(ProcessBuilder.Redirect.DISCARD);  // 丢弃错误输出
            Process proc = pb.start();
            // 通过 stdin 向 Prettier 进程传入内容
            proc.getOutputStream().write(content.getBytes(StandardCharsets.UTF_8));
            proc.getOutputStream().close();  // 关闭 stdin 流，触发 Prettier 处理

            // 读取 Prettier 格式化后的输出
            String output = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int exit = proc.waitFor();  // 等待进程结束并获取退出码
            Files.deleteIfExists(tempFile);  // 清理临时文件

            // Prettier 成功时返回格式化输出
            if (exit == 0 && !output.isEmpty()) {
                return output;
            }
        } catch (Exception e) {
            // Prettier 不可用时跳过格式化
            log.debug("Prettier not available, skipping: {}", e.getMessage());
        }

        return content;  // Prettier 不可用时返回原始内容
    }

    /** 根据解析器类型推断文件扩展名 */
    private String getExtension(String parser) {
        return switch (parser) {
            case "typescript", "babel-ts" -> "ts";
            case "javascript", "babel" -> "js";
            case "json" -> "json";
            case "html" -> "html";
            case "css" -> "css";
            default -> "txt";
        };
    }
}
