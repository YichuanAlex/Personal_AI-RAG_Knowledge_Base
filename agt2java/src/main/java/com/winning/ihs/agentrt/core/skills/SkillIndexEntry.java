package com.winning.ihs.agentrt.core.skills;

import java.util.List;

/** 技能索引条目 — 包含技能名称和文件列表 */
class SkillIndexEntry {
    final String name;         // 技能名称
    final List<String> files;  // 技能包含的文件列表

    SkillIndexEntry(String name, List<String> files) {
        this.name = name;
        this.files = files;
    }
}