package com.winning.ihs.agentrt.core.format;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;



import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * LSP 格式化集成 — 对应 TS 端 agent/formater/FormaterLSP.ts。
 * 通过语言服务器协议（LSP）连接格式化服务。
 */
public class FormaterLSP {
    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(FormaterLSP.class);

    /** 已注册的语言服务器映射，语言 -> 服务器路径 */
    private final Map<String, Path> languageServers = new ConcurrentHashMap<>();

    /** 连接指定语言的 LSP — 注册服务器路径用于后续格式化 */
    public void connect(String language) {
        // 完整实现：通过 stdio 启动 LSP 子进程
        log.info("LSP connect requested for language: {}", language);  // 记录连接请求
    }

    /** 通过 LSP 格式化内容 — 若 LSP 不可用则返回原始内容 */
    public String format(String content) {
        if (content == null || content.isEmpty()) return "";  // 空内容直接返回空字符串

        // 完整实现：发送 textDocument/formatting 请求给 LSP
        // 当前版本：基础空白规范化
        String[] lines = content.split("\n");
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            sb.append(line.stripTrailing()).append("\n");  // 去除行尾空白
        }
        return sb.toString();
    }

    /** 获取已注册的语言服务器映射 */
    public Map<String, Path> getLanguageServers() { return languageServers; }
}
