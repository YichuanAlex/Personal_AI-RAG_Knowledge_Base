package com.winning.ihs.agentrt.core.skills;

import java.util.List;
import java.util.Objects;

/**
    * 技能索引条目 — 记录一个远程技能包的文件清单
    * <p>
    * 用于 SkillDiscovery 解析远程 index.json 时，将每个技能条目映射为 name + files 列表
    * files 列表包含技能包下所有文件的相对路径（必须包含 "SKILL.md"）
    * 下载时按此列表逐一拉取到本地缓存目录
    * <p>
    * equals/hashCode 仅基于 name 判断唯一性（同名技能视为同一技能的不同版本）
 */
public final class SkillIndexEntry {

    /** 技能名称，对应 index.json 中的 "name" 字段 */
    private final String name;
    /** 技能包内文件相对路径列表，对应 index.json 中的 "files" 数组，不可变 */
    private final List<String> files;

    /**
        * @param name  技能名称
        * @param files 文件相对路径列表（null 安全，传入 null 时存为空列表）
     */
    public SkillIndexEntry(String name, List<String> files) {
        this.name = name;
        // 防御性拷贝：使用 List.copyOf 确保不可变且去除 null 引用
        this.files = files == null
                ? List.of()
                : List.copyOf(files);
    }

    public String getName() { return name; }
    public List<String> getFiles() { return files; }

    /**
        * equals 仅基于 name — 同名技能视为同一条目（用于去重判断，不比较文件列表）
        * <p>
        * 设计意图：SkillIndexEntry 是短期使用的中间对象，不放入 Set 或作为 Map key
        * equals 仅用于标识同名技能的版本冲突
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SkillIndexEntry)) return false;
        SkillIndexEntry that = (SkillIndexEntry) o;
        return Objects.equals(name, that.name);
    }

    /** hashCode 与 equals 对齐，仅基于 name */
    @Override
    public int hashCode() {
        return Objects.hash(name);
    }

    @Override
    public String toString() {
        return "SkillIndexEntry{name=" + name + ", files=" + files + "}";
    }
}