package com.winning.ihs.agentrt.core.format;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
    * 格式化器注册中心 — 按语言追踪可用的格式化器
 */
public class FormaterRegistry {

    /** 构造时注册全局单例 */
    public FormaterRegistry() { INSTANCE = this; }
    /** 全局单例引用 */
    public static volatile FormaterRegistry INSTANCE;  // volatile 保证多线程可见性
    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(FormaterRegistry.class);

    /** 格式化器注册表，语言 -> 格式化器信息 */
    private final ConcurrentHashMap<String, FormaterInfo> registry = new ConcurrentHashMap<>();

    /** 注册一个格式化器信息 */
    public void register(FormaterInfo info) {
        if (info == null || info.getLanguage() == null) {  // 校验必填字段
            log.warn("Cannot register formatter with null language");
            return;
        }
        registry.put(info.getLanguage(), info);  // 按语言存储格式化器
        log.info("Registered formatter: {} for language: {}", info.getName(), info.getLanguage());
    }

    /** 按语言查找格式化器信息 */
    public Optional<FormaterInfo> get(String language) {
        if (language == null) return Optional.empty();  // 语言为空时返回空 Optional
        return Optional.ofNullable(registry.get(language.toLowerCase()));  // 小写匹配查找
    }

    /** 列出所有已注册的格式化器 */
    public List<FormaterInfo> list() {
        return List.copyOf(registry.values());  // 返回不可变的格式化器列表
    }

    /** 初始化：注册默认格式化器并设置 INSTANCE 单例 */
    public void init() {
        INSTANCE = this;  // 设置全局单例
        // 注册各语言的默认格式化器
        register(FormaterInfo.builder().id("fmt-json").name("JSON Formatter").language("json").priority(10).build());
        register(FormaterInfo.builder().id("fmt-xml").name("XML Formatter").language("xml").priority(10).build());
        register(FormaterInfo.builder().id("fmt-html").name("HTML Formatter").language("html").priority(5).build());
        register(FormaterInfo.builder().id("fmt-java").name("Java Formatter").language("java").priority(8).build());
        register(FormaterInfo.builder().id("fmt-python").name("Python Formatter").language("python").priority(8).build());
        register(FormaterInfo.builder().id("fmt-typescript").name("TypeScript Formatter").language("typescript").priority(8).build());
        log.info("Default formatters registered: {} entries", registry.size());  // 记录注册数量
    }

    /** 获取格式化器注册表 */
    public ConcurrentHashMap<String, FormaterInfo> getRegistry() { return registry; }
}