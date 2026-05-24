package com.winning.ihs.agentrt.core.project;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * 存储 Schema 迁移 — 对应 TS 端 project/StorageMigrations.ts。
 *
 * 每个迁移接收存储根目录并执行 Schema 变更。
 * 迁移数组由 Storage.state() 在初始化时调用。
 */
public class StorageMigrations {

    /** 日志记录器 */
    private static final Logger log =
            LoggerFactory.getLogger(StorageMigrations.class);

    /**
     * 迁移步骤 — 对应 TS 端 StorageMigrations.MIGRATIONS。
     * 每个条目接收存储根目录并执行迁移。
     */
    public static final Migration[] MIGRATIONS = {
            // 版本 0 → 1：确保基础子目录存在
            StorageMigrations::migration1,
    };

    /** 迁移函数接口 */
    @FunctionalInterface
    public interface Migration {
        void run(String dir) throws Exception;  // 执行迁移，参数为存储根目录
    }

    /**
     * 迁移1：确保标准子目录存在。
     * 创建 session/、message/、part/、todo/、interact/、project/ 目录。
     */
    private static void migration1(String dir) throws IOException {
        String[] subdirs = {"session", "message", "part", "todo", "interact", "project"};  // 标准子目录列表
        for (String sub : subdirs) {
            Files.createDirectories(Path.of(dir, sub));  // 创建每个子目录
        }
        log.info("Migration 1 complete: ensured base subdirectories", Map.of("dir", dir));
    }
}