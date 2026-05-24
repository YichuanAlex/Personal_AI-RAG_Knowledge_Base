package com.winning.ihs.agentrt.core.bundle;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.BundleConfig;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Bundle 热重载工具 — 校验和计算与变更检测。
 * 提供文件/目录的 SHA-256 校验和计算和对比变更检测能力。
 */
public class BundleHotReloadUtils {
    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(BundleHotReloadUtils.class);

    /**
     * 计算指定路径的 SHA-256 校验和。
     * 对于目录，递归聚合所有文件的校验和。
     * @param path 文件或目录路径
     * @return 校验和十六进制字符串，失败时返回空字符串
     */
    public static String calculateChecksum(String path) {
        if (path == null || path.isEmpty()) return "";  // 路径为空时返回空字符串
        try {
            Path filePath = Path.of(path);
            if (!Files.exists(filePath)) return "";  // 文件不存在时返回空字符串
            MessageDigest digest = MessageDigest.getInstance("SHA-256");  // 使用 SHA-256 算法
            if (Files.isDirectory(filePath)) {
                aggregateDirectoryChecksum(filePath, digest);  // 目录：递归聚合文件校验和
            } else {
                byte[] bytes = Files.readAllBytes(filePath);  // 文件：直接读取内容
                digest.update(bytes);
            }
            // 将哈希值转为十六进制字符串
            byte[] hash = digest.digest();
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            log.warn("Checksum calculation failed for {}: {}", path, e.getMessage());
            return "";
        }
    }

    /** 递归聚合目录中所有文件到消息摘要中 */
    private static void aggregateDirectoryChecksum(Path dir, MessageDigest digest) throws Exception {
        try (Stream<Path> walk = Files.walk(dir)) {  // 递归遍历目录
            walk.filter(Files::isRegularFile)  // 仅处理普通文件
                .sorted()  // 排序保证校验和一致性
                .forEach(p -> {
                    try {
                        digest.update(p.toString().getBytes());  // 将文件路径纳入校验
                        digest.update(Files.readAllBytes(p));    // 将文件内容纳入校验
                    } catch (Exception e) {
                        log.warn("Skipping file in checksum: {}", p);
                    }
                });
        }
    }

    /**
     * 检测指定路径相比前一次校验和是否发生变更。
     * @param path 文件或目录路径
     * @param previousChecksum 之前的校验和
     * @return 发生变更返回 true，否则返回 false
     */
    public static boolean hasChanged(String path, String previousChecksum) {
        if (path == null || previousChecksum == null) return false;  // 参数为空时返回未变更
        String currentChecksum = calculateChecksum(path);  // 计算当前校验和
        return !currentChecksum.equals(previousChecksum);  // 对比新旧校验和
    }

    /**
     * 根据 AgentRTProperties 和 bundleId 解析 Bundle 路径。
     * @param props AgentRT 配置属性
     * @param bundleId Bundle 唯一标识
     * @return 匹配的 Bundle 路径，未找到时返回空字符串
     */
    public static String getBundlePath(AgentRTProp props, String bundleId) {
        if (props == null || bundleId == null) return "";  // 参数为空时返回空字符串
        return props.getBundles().stream()
                .filter(b -> b.getId().equals(bundleId) && b.isEnabled())  // 按 ID 和启用状态过滤
                .findFirst()
                .map(BundleConfig::getPath)  // 提取路径
                .orElse("");  // 未找到时返回空字符串
    }
}