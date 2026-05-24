package com.winning.ihs.agentrt.core.agt2ui;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

/**
 * A2UI 门面服务 — 对应 TS 端 agent/a2ui/A2ui.ts。
 * 负责 Agent UI 的资源扫描与权限校验。
 */
@Service
public class A2ui {

    public A2ui() { INSTANCE = this; }  // 构造时注册全局单例
    /** 全局单例引用，供其他组件直接访问 */
    public static volatile A2ui INSTANCE; // volatile 保证多线程可见性
    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(A2ui.class);

    // 默认允许访问的资源类型列表
    private static final List<String> ALLOWED_TYPES = List.of(
            "component", "form", "dashboard", "notification", "dialog"  // 支持的 UI 资源类型：组件、表单、仪表盘、通知、对话框
    );

    /** 扫描 Agent 可用的 A2UI 资源列表 */
    public List<A2uiSchema.A2uiResource> scanResources(String agentName) {
        List<A2uiSchema.A2uiResource> resources = new ArrayList<>();

        // 从项目根目录开始扫描 A2UI 资源文件
        Path projectRoot = Path.of(".").toAbsolutePath().normalize();
        try {
            // 递归遍历项目目录（最大深度4层），查找 .a2ui.json / .a2ui.yaml 文件
            Files.walk(projectRoot, 4)
                    .filter(p -> {
                        String name = p.getFileName().toString();
                        return name.endsWith(".a2ui.json") || name.endsWith(".a2ui.yaml");  // 匹配 A2UI 资源文件扩展名
                    })
                    .limit(100)  // 限制最多扫描100个资源文件
                    .forEach(p -> {
                        String relPath = projectRoot.relativize(p).toString();  // 计算相对路径
                        resources.add(A2uiSchema.A2uiResource.builder()
                                .name(p.getFileName().toString())
                                .type("component")  // 默认类型设为 component
                                .description("A2UI resource: " + relPath)
                                .path(relPath)
                                .build());
                    });
        } catch (Exception e) {
            // 扫描异常时仅记录调试日志，不中断流程
            log.debug("A2UI scan error: {}", e.getMessage());
        }

        log.info("A2UI scanned {} resources for agent {}", resources.size(), agentName);  // 输出扫描结果统计
        return resources;
    }

    /** 检查 Agent 是否有权访问指定资源 */

    public boolean isAllowed(String agentName, String resource) {
        // 默认策略：已知资源类型允许访问
        String lowerResource = resource.toLowerCase();  // 资源名称转小写便于匹配
        for (String type : ALLOWED_TYPES) {  // 遍历允许的类型列表
            if (lowerResource.contains(type)) {  // 资源名包含允许的类型关键词则放行
                return true;
            }
        }
        log.debug("A2UI denied access: agent={} resource={}", agentName, resource);  // 拒绝时记录调试日志
        return false;
    }
}
