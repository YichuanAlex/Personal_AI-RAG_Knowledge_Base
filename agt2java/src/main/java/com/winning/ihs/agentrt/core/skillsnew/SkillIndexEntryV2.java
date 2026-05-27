package com.winning.ihs.agentrt.core.skillsnew;

import java.util.List;
import java.util.Objects;

/**
 * 技能索引条目 — name + files 列表。
 * 用于技能扫描时记录每个技能对应的文件路径集合。
 */
public final class SkillIndexEntryV2 {

    private final String name;
    private final List<String> files;

    public SkillIndexEntryV2(String name, List<String> files) {
        this.name = name;
        this.files = files == null
                ? List.of()
                : List.copyOf(files);
    }

    public String getName() { return name; }
    public List<String> getFiles() { return files; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SkillIndexEntryV2)) return false;
        SkillIndexEntryV2 that = (SkillIndexEntryV2) o;
        return Objects.equals(name, that.name);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name);
    }

    @Override
    public String toString() {
        return "SkillIndexEntryV2{name=" + name + ", files=" + files + "}";
    }
}