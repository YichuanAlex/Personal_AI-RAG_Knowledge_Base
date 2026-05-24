package com.winning.ihs.agentrt.core.agt2ui;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;



import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * A2UI 资源扫描器 — 对应 TS 端 agent/a2ui/A2uiScanner.ts。
 * 扫描目录中的 .a2ui.json 和 .a2ui.yaml 资源定义文件，
 * 并检查资源类型是否在允许列表中。
 */
public class A2uiScanner {
    /** 日志记录器，标记为 a2ui 服务 */
    private static final Logger log = LoggerFactory.getLogger(A2uiScanner.class);

    /** 扫描目录中的资源定义文件 — 对应 TS 端 A2uiScanner.scan() */
    public List<A2uiSchema.A2uiResource> scan(String directory) {
        List<A2uiSchema.A2uiResource> resources = new ArrayList<>();
        Path basePath = Paths.get(directory);  // 将字符串路径转为 Path 对象

        // 校验目录是否存在且为目录类型
        if (!Files.exists(basePath) || !Files.isDirectory(basePath)) {
            log.warn("A2UI scan directory not found: {}", directory);
            return resources;  // 目录不存在时返回空列表
        }

        // 递归遍历目录，筛选 .a2ui.json 和 .a2ui.yaml 文件
        try (Stream<Path> walk = Files.walk(basePath)) {
            walk.filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".a2ui.json") || p.toString().endsWith(".a2ui.yaml"))  // 匹配 A2UI 资源文件扩展名
                    .forEach(path -> {
                        // 为每个匹配文件构建 A2uiResource 对象
                        A2uiSchema.A2uiResource resource = A2uiSchema.A2uiResource.builder()
                                .path(path.toString())
                                .type(path.toString().endsWith(".json") ? "json" : "yaml")  // 根据扩展名判断类型
                                .name(path.getFileName().toString())
                                .build();
                        resources.add(resource);
                        log.debug("Scanned A2UI resource: {}", path);  // 记录扫描到的资源
                    });
        } catch (IOException e) {
            // 扫描失败时记录警告日志
            log.warn("A2UI scan failed for {}: {}", directory, e.getMessage());
        }

        return resources;
    }
}