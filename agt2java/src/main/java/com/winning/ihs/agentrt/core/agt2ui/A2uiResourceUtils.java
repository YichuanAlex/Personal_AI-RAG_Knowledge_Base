package com.winning.ihs.agentrt.core.agt2ui;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;



import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * A2UI 资源工具类 — 提供资源查找、过滤和校验等静态方法。
 */
public class A2uiResourceUtils {
    /** 日志记录器，标记为 a2ui 服务 */
    private static final Logger log = LoggerFactory.getLogger(A2uiResourceUtils.class);

    /**
     * 按名称查找资源（大小写不敏感匹配）。
     *
     * @param resources 要搜索的资源列表
     * @param name      要查找的资源名称
     * @return 包含匹配资源的 Optional，若未找到则为 empty
     */
    public static Optional<A2uiResource> findByName(List<A2uiResource> resources, String name) {
        // 入参为空时直接返回空结果
        if (resources == null || name == null) {
            return Optional.empty();
        }
        // 大小写不敏感匹配资源名称
        return resources.stream()
                .filter(r -> name.equalsIgnoreCase(r.getName()))
                .findFirst();
    }

    /**
     * 按类型过滤资源列表。
     *
     * @param resources 要过滤的资源列表
     * @param type      过滤类型（大小写不敏感）
     * @return 匹配指定类型的资源列表
     */
    public static List<A2uiResource> filterByType(List<A2uiResource> resources, String type) {
        // 入参为空时返回空列表
        if (resources == null || type == null) {
            return List.of();
        }
        // 大小写不敏感过滤资源类型
        return resources.stream()
                .filter(r -> type.equalsIgnoreCase(r.getType()))
                .collect(Collectors.toList());
    }

    /**
     * 校验资源是否包含所有必填字段。
     * 必填字段：name、type、path。
     *
     * @param resource 要校验的资源
     * @return 资源有效返回 true，否则返回 false
     */
    public static boolean validate(A2uiResource resource) {
        // 空引用直接返回无效
        if (resource == null) {
            return false;
        }
        // 校验 name、type、path 三个必填字段不为空且非空白
        boolean valid = resource.getName() != null && !resource.getName().isBlank()
                && resource.getType() != null && !resource.getType().isBlank()
                && resource.getPath() != null && !resource.getPath().isBlank();
        if (!valid) {
            log.debug("A2UI resource validation failed: {}", resource);  // 校验失败时记录调试日志
        }
        return valid;
    }
}
