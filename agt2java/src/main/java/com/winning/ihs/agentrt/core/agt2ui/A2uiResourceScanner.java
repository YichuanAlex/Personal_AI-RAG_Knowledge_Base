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
 * A2UI 资源扫描器 — 扫描目录中的 .a2ui 资源定义文件。
 * 支持 .a2ui.json 和 .a2ui.yaml 格式。
 */
public class A2uiResourceScanner {
    /** 日志记录器，标记为 a2ui 服务 */
    private static final Logger log = LoggerFactory.getLogger(A2uiResourceScanner.class);

    /**
     * 扫描目录中的 .a2ui.json 和 .a2ui.yaml 资源定义文件。
     *
     * @param directory 要扫描的目录路径
     * @return 发现的 A2uiResource 条目列表
     */
    public List<A2uiResource> scan(String directory) {
        List<A2uiResource> resources = new ArrayList<>();
        Path basePath = Paths.get(directory);  // 将字符串路径转为 Path 对象

        // 校验目录是否存在且为目录类型
        if (!Files.exists(basePath) || !Files.isDirectory(basePath)) {
            log.warn("A2UI resource scan directory not found: {}", directory);
            return resources;  // 目录不存在时返回空列表
        }

        // 递归遍历目录，筛选 .a2ui.json 和 .a2ui.yaml 文件
        try (Stream<Path> walk = Files.walk(basePath)) {
            walk.filter(Files::isRegularFile)
                    .filter(p -> {
                        String name = p.getFileName().toString();
                        return name.endsWith(".a2ui.json") || name.endsWith(".a2ui.yaml");  // 匹配 A2UI 资源文件扩展名
                    })
                    .forEach(path -> {
                        String fileName = path.getFileName().toString();
                        String resType = fileName.endsWith(".json") ? "json" : "yaml";  // 根据扩展名判断资源类型
                        A2uiResource resource = A2uiResource.builder()
                                .name(fileName)
                                .type(resType)
                                .description("A2UI resource: " + path)
                                .path(path.toString())
                                .build();
                        resources.add(resource);
                        log.debug("Scanned A2UI resource: {}", path);  // 记录每个扫描到的资源
                    });
        } catch (IOException e) {
            // 扫描失败时记录警告日志
            log.warn("A2UI resource scan failed for {}: {}", directory, e.getMessage());
        }

        return resources;
    }
}
