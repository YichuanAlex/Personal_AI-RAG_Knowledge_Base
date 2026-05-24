package com.winning.ihs.agentrt.core.skills;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.BundleConfig;
import com.winning.ihs.agentrt.core.config.SkillsConfig;
import com.winning.ihs.agentrt.core.project.Instance;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 技能服务 — 技能发现、加载和管理的核心服务类。
 * 负责扫描所有技能来源（bundle 目录、项目/全局外部目录、向上遍历、配置额外路径、远程 URL），
 * 加载并缓存技能列表，注册斜杠命令。
 */
@Service
public class SkillService {

    public static volatile SkillService INSTANCE; // 全局单例引用
    private static final Logger log = LoggerFactory.getLogger(SkillService.class);

    private final SkillScanner scanner;           // 技能目录扫描器
    private final SkillFileParser fileParser;     // 技能文件解析器
    private LinkedHashMap<String, SkillInfo> cache = null; // 技能缓存（按名称索引）

    public SkillService(SkillScanner scanner, SkillFileParser fileParser) {
        this.scanner = scanner;
        this.fileParser = fileParser;
        INSTANCE = this; // 设置全局单例
    }

    /** 列出所有已发现的技能 — 使用缓存避免重复扫描 */
    public List<SkillInfo> listSkills() {
        if (cache != null) return new ArrayList<>(cache.values());

        List<SkillInfo> discovered = new ArrayList<>();
        String cwd = Instance.directory();
        String home = System.getProperty("user.home");
        SkillsConfig skillsConfig = AgentRTProp.INSTANCE.getSkills();

        // 1. Bundle 目录扫描
        for (BundleConfig bundle : AgentRTProp.INSTANCE.getBundles()) {
            if (!bundle.isEnabled()) continue;
            Path bundlePath = Path.of(bundle.getPath());
            scanner.scanForSkills(bundlePath, bundle.getId(), discovered);
        }

        // 2. 项目级外部目录扫描
        if (!skillsConfig.isDisableExternal()) {
            for (String extDir : SkillScanner.EXTERNAL_DIRS) {
                for (String skillSubdir : SkillScanner.EXTERNAL_SKILL_SUBDIRS) {
                    scanner.scanExternalSkillDir(Path.of(cwd, extDir, skillSubdir), "project-" + extDir, discovered);
                }
            }
            for (String skillSubdir : SkillScanner.AGENTRT_SKILL_SUBDIRS) {
                scanner.scanExternalSkillDir(Path.of(cwd, ".agentrt", skillSubdir), "project-agentrt", discovered);
            }

            // 3. 全局外部目录扫描
            for (String extDir : SkillScanner.EXTERNAL_DIRS) {
                for (String skillSubdir : SkillScanner.EXTERNAL_SKILL_SUBDIRS) {
                    scanner.scanExternalSkillDir(Path.of(home, extDir, skillSubdir), "global-" + extDir, discovered);
                }
            }

            // 4. 从当前目录向上遍历查找
            scanner.walkUpForSkills(Path.of(cwd), discovered);
        }

        // 5. 配置额外路径扫描
        for (String item : skillsConfig.getPaths()) {
            String expanded = item.startsWith("~/") ? Path.of(home, item.substring(2)).toString() : item;
            Path dir = Path.of(expanded).isAbsolute() ? Path.of(expanded) : Path.of(cwd, expanded);
            if (!Files.isDirectory(dir)) {
                log.warn("Skill path not found: {}", dir);
                continue;
            }
            scanner.scanForSkills(dir, "config-path-" + item, discovered);
        }

        // 6. 远程技能 URL 拉取
        SkillDiscovery discovery = new SkillDiscoveryImpl();
        for (String url : skillsConfig.getUrls()) {
            try {
                List<String> pulledDirs = discovery.pull(url);
                for (String dir : pulledDirs) {
                    scanner.scanForSkills(Path.of(dir), "remote-" + url, discovered);
                }
            } catch (Exception e) {
                log.warn("Failed to pull skills from {}: {}", url, e.getMessage());
            }
        }

        cache = new LinkedHashMap<>();
        for (SkillInfo s : discovered) {
            if (cache.containsKey(s.name)) {
                log.warn("Duplicate skill name '{}': existing={}, skipping={}", s.name, cache.get(s.name).directory, s.directory);
            } else {
                cache.put(s.name, s);
            }
        }

        log.info("Loaded {} skills", cache.size());

        try {
            SlashSkillRegistry.INSTANCE.register(new ArrayList<>(cache.values()));
        } catch (Exception e) {
            // SlashSkillRegistry 可能尚未初始化
        }

        return new ArrayList<>(cache.values());
    }

    /** 按名称获取技能 — 缓存未加载时先触发完整扫描 */
    public SkillInfo getSkill(String name) {
        if (cache == null) listSkills();
        return cache.get(name);
    }

    /** 清除缓存 — 强制下次调用时重新扫描所有技能来源 */
    public void invalidateCache() {
        cache = null;
    }

    // ===== 技能信息模型 =====

    /** 技能信息数据类 — 描述技能的完整元数据和内容 */
    public static class SkillInfo {
        public String name;          // 技能名称
        public String bundleId;      // 所属 bundle 标识
        public String description;   // 技能描述
        public String content;       // 技能正文内容
        public Path directory;       // 技能所在目录路径
        public boolean hidden;       // 是否隐藏
        public List<String> agents;  // 适用代理列表

        public SkillInfo() { }

        public SkillInfo(String name) {
            this.name = name;
        }

        public String getName() { return this.name; }
        public void setName(String name) { this.name = name; }
        public String getBundleId() { return bundleId; }
        public void setBundleId(String bundleId) { this.bundleId = bundleId; }
        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }
        public String getContent() { return content; }
        public void setContent(String content) { this.content = content; }
        public Path getDirectory() { return directory; }
        public void setDirectory(Path directory) { this.directory = directory; }
        public boolean isHidden() { return hidden; }
        public void setHidden(boolean hidden) { this.hidden = hidden; }
        public List<String> getAgents() { return agents; }
        public void setAgents(List<String> agents) { this.agents = agents; }
    }
}