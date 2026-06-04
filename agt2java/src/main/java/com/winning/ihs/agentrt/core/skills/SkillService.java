package com.winning.ihs.agentrt.core.skills;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.BundleConfig;
import com.winning.ihs.agentrt.core.config.SkillsConfig;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.core.resource.ResourceEntry;
import com.winning.ihs.agentrt.core.resource.ResourceService;
import com.winning.ihs.agentrt.core.resource.ResourceType;
import com.winning.ihs.agentrt.core.skills.SkillFileParser;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 技能服务 — 技能发现、加载和管理的核心服务类。
 * <p>
 * 负责扫描 6 类技能来源并聚合为统一的技能列表：
 * <ol>
 *   <li>Bundle 目录 — agentrt.yaml 中配置的 bundles[].path 下扫描</li>
 *   <li>项目级外部目录 — cwd/.claude/skills/、cwd/.agents/skills/、cwd/.agentrt/skill(s)/</li>
 *   <li>全局外部目录 — ~/.claude/skills/、~/.agents/skills/</li>
 *   <li>向上遍历 — 从 cwd 向上逐层检查约定目录</li>
 *   <li>配置额外路径 — skills.paths 中指定的目录</li>
 *   <li>远程 URL — skills.urls 中指定的远程 index.json，通过 SkillDiscovery 拉取</li>
 * </ol>
 * <p>
 * 缓存策略：首次调用 listSkills() 触发全量扫描并缓存结果，
 * 后续调用直接返回缓存。调用 invalidateCache() 可强制重新扫描。
 * <p>
 * 去重策略：同名技能只保留第一个发现的，后续重复记录 warn 日志。
 * <p>
 * Spring Bean（@Service），构造时设置全局 INSTANCE。
 */
@Service
public class SkillService {

    /** 全局单例引用 — 供 DependSkillChecker 等非 Spring 组件直接访问 */
    public static volatile SkillService INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(SkillService.class);

    /** 技能目录扫描器（内部已注入 SkillFileParser） */
    private final SkillScanner scanner;
    private final SkillFileParser fileParser;
    /** 技能缓存 — 按名称索引的有序 Map，null 表示尚未加载 */
    private LinkedHashMap<String, SkillInfo> cache = null;

    /**
     * @param scanner Spring 注入的技能扫描器
     */
    public SkillService(SkillScanner scanner, SkillFileParser fileParser) {
        this.scanner = scanner;
        this.fileParser = fileParser;
        INSTANCE = this; // 设置全局单例
    }

    /**
     * 列出所有已发现的技能 — 使用缓存避免重复扫描。
     * <p>
     * 首次调用时依次扫描 6 类来源，聚合去重后缓存。
     * 后续调用直接返回缓存副本。
     *
     * @return 所有已发现的技能列表（防御性拷贝）
     */
    public List<SkillInfo> listSkills() {
        // 缓存命中 → 直接返回（无锁快速路径）
        if (cache != null) return new ArrayList<>(cache.values());

        // Double-check locking: 防止多线程同时触发全量扫描
        synchronized (this) {
            if (cache != null) return new ArrayList<>(cache.values());

        List<SkillInfo> discovered = new ArrayList<>();
        String cwd = Instance.directory();  // 当前工作目录
        String home = System.getProperty("user.home");  // 用户主目录
        SkillsConfig skillsConfig = AgentRTProp.INSTANCE.getSkills();

        // === 来源 0：数字空间 system / agents / doppel ===
        if (ResourceService.isDigitalSpaceEnabled() && ResourceService.INSTANCE != null) {
            contributeDigitalSpaceSkills(discovered);
        } else if (!AgentRTProp.INSTANCE.getBundles().isEmpty()) {
            // === 来源 1：Bundle 目录扫描（仅未启用数字空间时） ===
            for (BundleConfig bundle : AgentRTProp.INSTANCE.getBundles()) {
                if (!bundle.isEnabled()) continue;
                Path bundlePath = Path.of(bundle.getPath());
                scanner.scanForSkills(bundlePath, bundle.getId(), discovered);
            }
        }

        // === 来源 2 & 3：外部目录扫描（项目级 + 全局） ===
        if (!skillsConfig.isDisableExternal()) {
            // 来源 2a：项目级 .claude/skills 和 .agents/skills
            for (String extDir : SkillScanner.EXTERNAL_DIRS) {
                for (String skillSubdir : SkillScanner.EXTERNAL_SKILL_SUBDIRS) {
                    scanner.scanExternalSkillDir(Path.of(cwd, extDir, skillSubdir), "project-" + extDir, discovered);
                }
            }
            // 来源 2b：项目级 .agentrt/skill(s)
            for (String skillSubdir : SkillScanner.AGENTRT_SKILL_SUBDIRS) {
                scanner.scanExternalSkillDir(Path.of(cwd, ".agentrt", skillSubdir), "project-agentrt", discovered);
            }

            // 来源 3：全局 ~/.claude/skills 和 ~/.agents/skills
            for (String extDir : SkillScanner.EXTERNAL_DIRS) {
                for (String skillSubdir : SkillScanner.EXTERNAL_SKILL_SUBDIRS) {
                    scanner.scanExternalSkillDir(Path.of(home, extDir, skillSubdir), "global-" + extDir, discovered);
                }
            }

            // === 来源 4：从当前目录向上遍历查找 ===
            scanner.walkUpForSkills(Path.of(cwd), discovered);
        }

        // === 来源 5：配置额外路径扫描 ===
        // 支持绝对路径、相对路径（相对 cwd）和 ~ 开头的 home 路径
        for (String item : skillsConfig.getPaths()) {
            // 展开 ~ 为用户主目录
            String expanded = item.startsWith("~/") ? Path.of(home, item.substring(2)).toString() : item;
            // 相对路径以 cwd 为基准
            Path dir = Path.of(expanded).isAbsolute() ? Path.of(expanded) : Path.of(cwd, expanded);
            if (!Files.isDirectory(dir)) {
                log.warn("Skill path not found: {}", dir);
                continue;
            }
            scanner.scanForSkills(dir, "config-path-" + item, discovered);
        }

        // === 来源 6：远程技能 URL 拉取 ===
        // 从远程 index.json 下载技能文件到本地缓存，再扫描
        SkillDiscovery discovery = new SkillDiscovery(skillsConfig.isForceRefresh());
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

        // === 去重缓存构建 ===
        cache = new LinkedHashMap<>();
        for (SkillInfo s : discovered) {
            if (cache.containsKey(s.getName())) {
                // 同名技能已存在 → 记录 warn 并跳过（先到先得）
                log.warn("Duplicate skill name '{}': existing={}, skipping={}",
                        s.getName(), cache.get(s.getName()).getDirectory(), s.getDirectory());
            } else {
                cache.put(s.getName(), s);
            }
        }

        log.info("Loaded {} skills", cache.size());

        // === 注册斜杠命令 ===
        try {
            SlashSkillRegistry.INSTANCE.register(new ArrayList<>(cache.values()));
        } catch (Exception e) {
            // SlashSkillRegistry 可能尚未初始化（启动顺序问题），忽略
        }

        return new ArrayList<>(cache.values());
        } // end synchronized
    }

    /**
     * 按名称获取技能 — 缓存未加载时先触发完整扫描。
     *
     * @param name 技能名称
     * @return 匹配的 SkillInfo；未找到时返回 null
     */
    public SkillInfo getSkill(String name) {
        if (cache == null) listSkills();
        return cache.get(name);
    }

    /**
     * 清除缓存 — 强制下次调用 listSkills() 时重新扫描所有技能来源。
     * 用于技能文件变更后刷新。
     */
    public void invalidateCache() {
        cache = null;
        // 同步清空斜杠命令注册表，避免缓存刷新期间命令映射不一致 (#16)
        if (SlashSkillRegistry.INSTANCE != null) {
            SlashSkillRegistry.INSTANCE.register(List.of());
        }
    }

    private void contributeDigitalSpaceSkills(List<SkillInfo> discovered) {
        ResourceService resources = ResourceService.INSTANCE;
        if (resources == null) {
            return;
        }
        if (resources.listByType(ResourceType.SKILL).isEmpty() && ResourceService.isDigitalSpaceEnabled()) {
            log.info("Digital space skill index empty, triggering scanAll()");
            resources.scanAll();
        }
        for (ResourceEntry entry : resources.listByType(ResourceType.SKILL)) {
            try {
                discovered.add(fileParser.loadSkillFile(entry.getFilePath(), entry.getSourceId()));
            } catch (SkillErrors.InvalidError | SkillErrors.NameMismatchError e) {
                log.warn("Invalid digital space skill {}: {}", entry.getFilePath(), e.getMessage());
            } catch (Exception e) {
                log.warn("Failed to load digital space skill {}: {}", entry.getFilePath(), e.getMessage());
            }
        }
    }

    /**
     * 获取当前已连接的 MCP 服务名称集合。
     * 通过 McpClientService 查询其 statusMap，过滤 status="connected" 的条目。
     * 供 SkillTool 元数据注入时判断 MCP 依赖可用性。
     *
     * @return 已连接的 MCP 服务名称集合；McpClientService 未初始化时返回空集合
     */
    public Set<String> getConnectedMcpNames() {
        return SkillUtils.getConnectedMcpNames();
    }
}