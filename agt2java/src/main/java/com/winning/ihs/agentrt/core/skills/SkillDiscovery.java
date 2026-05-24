package com.winning.ihs.agentrt.core.skills;

import java.util.List;

/**
 * 技能发现接口 — 定义从远程 URL 拉取技能文件的接口，
 * 实现类负责下载和缓存技能文件。
 */
public interface SkillDiscovery {

    /**
     * 从远程 URL 拉取技能，下载索引和技能文件，缓存到本地。
     *
     * @param url 指向技能索引的基础 URL（如 https://example.com/.well-known/skills/）
     * @return 拉取到的技能所在本地目录列表
     */
    List<String> pull(String url);
}