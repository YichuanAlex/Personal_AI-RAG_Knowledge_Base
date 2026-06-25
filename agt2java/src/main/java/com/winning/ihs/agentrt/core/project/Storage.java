package com.winning.ihs.agentrt.core.project;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

/**
 * Key-Value JSON 文件存储 — 对应 TS 端 project/Storage.ts。
 *
 * 所有 session/message/part/todo/project/interact 数据以 JSON 文件形式
 * 写入存储根目录（配置：deployment.standalone.sessionDir）。
 *
 * Key 格式：String[]，每个元素为目录组件，最后一个为文件名。
 * 示例：["session", projectID, sessionID] -> {root}/session/{projectID}/{sessionID}.json
 *
 * 初始化逻辑委托给 StorageInitializer。
 */
public class Storage {

    /** 日志记录器 */
    private static final Logger log =
            LoggerFactory.getLogger(Storage.class);

    /** Jackson ObjectMapper，注册 JavaTimeModule 支持 Java 时间类型，忽略未知字段兼容 deprecated getter */
    private static final ObjectMapper mapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    /**
     * 重置存储状态 — 测试中使用，清除缓存目录。
     */
    public static void reset() {
        StorageInitializer.reset();  // 委托给 StorageInitializer
    }

    /**
     * 是否为 standalone 模式 — standalone 模式下文件为主存储，不写数据库。
     */
    public static boolean isDisk() {
        return StorageInitializer.isDisk();
    }

    /**
     * 是否应写会话文件到磁盘 — 对齐 TS shouldWriteSessionToDisk()。
     */
    public static boolean shouldWriteSessionToDisk() {
        return StorageInitializer.shouldWriteSessionToDisk();
    }

    /**
     * 解析存储目录并运行待处理的迁移 — 对应 TS 端 Storage.state()。
     */
    public static StorageState state() {
        return StorageInitializer.state();  // 委托给 StorageInitializer
    }

    /**
     * 从 key 路径读取 JSON — 对应 TS 端 Storage.read<T>()。
     */
    @SuppressWarnings("unchecked")
    public static <T> T read(String[] key, Class<T> type) {
        StorageState state = state();
        Path target = state.resolve(key);  // 将 key 解析为文件路径
        try {
            String content = Files.readString(target);
            if (type == String.class) return (T) content;  // String 类型直接返回内容
            return mapper.readValue(content, type);  // 其他类型使用 Jackson 反序列化
        } catch (IOException e) {
            throw new NotFoundError("Resource not found: " + target.toAbsolutePath());
        }
    }

    /**
     * 向 key 路径写入 JSON — 对应 TS 端 Storage.write<T>()。
     */
    public static <T> void write(String[] key, T content) {
        StorageState state = state();
        Path target = state.resolve(key);  // 将 key 解析为文件路径
        try {
            Files.createDirectories(target.getParent());  // 确保父目录存在
            String json = mapper.writerWithDefaultPrettyPrinter().writeValueAsString(content);  // 序列化为 JSON
            Files.writeString(target, json);  // 写入文件
        } catch (IOException e) {
            log.error("Storage write failed", Map.of("key", String.join("/", key), "error", e.getMessage()));
        }
    }

    /**
     * 读取-修改-写入 — 对应 TS 端 Storage.update<T>()。
     */
    @SuppressWarnings("unchecked")
    public static <T> T update(String[] key, Consumer<T> fn, Class<T> type) {
        StorageState state = state();
        Path target = state.resolve(key);  // 将 key 解析为文件路径
        try {
            String contentStr = Files.readString(target);  // 读取当前内容
            T content;
            if (type == String.class) {
                content = (T) contentStr;  // String 类型直接使用
            } else {
                content = mapper.readValue(contentStr, type);  // 反序列化为目标类型
            }
            fn.accept(content);  // 应用修改函数
            String json = mapper.writerWithDefaultPrettyPrinter().writeValueAsString(content);  // 序列化修改后的内容
            Files.writeString(target, json);  // 写回文件
            return content;
        } catch (IOException e) {
            throw new NotFoundError("Resource not found: " + target);
        }
    }

    /**
     * 删除 key 路径的 JSON 文件 — 对应 TS 端 Storage.remove()。
     */
    public static void remove(String[] key) {
        StorageState state = state();
        Path target = state.resolve(key);  // 将 key 解析为文件路径
        try {
            Files.deleteIfExists(target);  // 删除文件（不存在时也不报错）
        } catch (IOException e) {
            log.warn("Storage remove failed", Map.of("key", String.join("/", key), "error", e.getMessage()));
        }
    }

    /**
     * 列出前缀下的所有 key — 对应 TS 端 Storage.list()。
     */
    public static List<String[]> list(String[] prefix) {
        StorageState state = state();
        Path base = state.rawDir();  // 获取存储根目录
        // 逐段拼接前缀路径
        for (String p : prefix) {
            base = base.resolve(p);
        }
        List<String[]> result = new ArrayList<>();
        try {
            if (!Files.exists(base)) return result;  // 基路径不存在时返回空列表
            // 遍历基路径下的所有 .json 文件
            Files.walk(base)
                    .filter(Files::isRegularFile)  // 仅处理普通文件
                    .filter(p -> p.toString().endsWith(".json"))  // 仅处理 JSON 文件
                    .forEach(p -> {
                        // 将文件路径转为相对 key 数组
                        Path relative = state.rawDir().relativize(p);  // 计算相对路径
                        String pathStr = relative.toString();
                        String withoutExt = pathStr.substring(0, pathStr.length() - 5);  // 去除 .json 后缀
                        String[] parts = withoutExt.split(File.separator.replace("\\", "\\\\"));  // 拆分为 key 数组
                        result.add(parts);
                    });
            result.sort(Comparator.comparing(a -> String.join("/", a)));  // 按 key 字典序排序
        } catch (IOException e) {
            log.warn("Storage list failed", Map.of("prefix", String.join("/", prefix), "error", e.getMessage()));
        }
        return result;
    }

    /**
     * NotFoundError — 对应 TS 端 Storage.NotFoundError。
     * 读取或更新时目标文件不存在时抛出。
     */
    public static class NotFoundError extends RuntimeException {
        public NotFoundError(String message) {
            super(message);
        }
    }
}