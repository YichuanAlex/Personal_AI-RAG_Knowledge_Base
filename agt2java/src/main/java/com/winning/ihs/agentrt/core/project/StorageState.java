package com.winning.ihs.agentrt.core.project;

import java.nio.file.Path;

/**
 * 已解析的存储状态 — 对应 TS 端 Storage.state() 返回的 { dir }。
 * 从 Storage 内部类提取到独立文件。
 */
public class StorageState {
    private final Path dir;  // 存储根目录路径

    /** 构造器，指定存储目录 */
    public StorageState(String dir) {
        this.dir = Path.of(dir);  // 将字符串路径转为 Path 对象
    }

    /** 获取存储目录字符串 */
    public String dir() {
        return dir.toString();  // 返回目录的字符串表示
    }

    /** 将 key 数组解析为文件路径 — 每段为目录，末段加 .json 后缀 */
    Path resolve(String[] key) {
        Path p = dir;
        for (String segment : key) {  // 逐段拼接路径
            p = p.resolve(segment);
        }
        return Path.of(p + ".json");  // 末段追加 .json 扩展名
    }

    /** 获取原始目录 Path 对象 */
    Path rawDir() {
        return dir;
    }
}