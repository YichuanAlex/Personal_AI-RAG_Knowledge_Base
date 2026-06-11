package com.winning.ihs.agentrt.core.format;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import java.util.Map;


/**
 * 格式化器服务门面 — 通过注册中心或降级策略提供 format() 方法。
 */
public class FormaterService {

    /** 构造时注册全局单例 */
    public FormaterService() { INSTANCE = this; }
    /** 全局单例引用 */
    public static volatile FormaterService INSTANCE;  // volatile 保证多线程可见性
    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(FormaterService.class);


    /** 根据语言格式化内容 — 无注册格式化器时降级使用 Formater.format() */

    public String format(String content, String language) {
        if (content == null || content.isEmpty()) return "";  // 空内容直接返回空字符串
        // 语言为空时降级使用默认格式化器
        if (language == null) {
            Formater formater = new Formater();
            return formater.format(content, language);
        }

        // 根据语言类型选择对应的格式化组
        switch (language.toLowerCase()) {
            case "json":       // JSON 格式化
                return FormaterGroup1.formatJson(content);
            case "xml":        // XML 格式化
                return FormaterGroup1.formatXml(content);
            case "html":       // HTML 格式化
                return FormaterGroup3.formatHtml(content);
            case "css":        // CSS 格式化
                return FormaterGroup3.formatCss(content);
            case "markdown":   // Markdown 格式化
                return FormaterGroup3.formatMarkdown(content);
            case "java":       // Java 格式化
                return FormaterGroup2.formatJava(content);
            case "python":     // Python 格式化
                return FormaterGroup2.formatPython(content);
            case "typescript": // TypeScript 格式化
                return FormaterGroup2.formatTypeScript(content);
            default:           // 其他语言降级使用默认格式化器
                Formater formater = new Formater();
                return formater.format(content, language);
        }
    }
}
