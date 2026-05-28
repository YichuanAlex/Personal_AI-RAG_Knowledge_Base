package com.winning.ihs.agentrt.core.skills;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Component;

import com.winning.ihs.agentrt.core.skills.SkillFileParser;
import com.winning.ihs.agentrt.core.skills.SkillInfo;
import com.winning.ihs.agentrt.core.skills.SkillErrors;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 技能目录扫描器 — 遍历文件系统目录树发现 SKILL.md 文件并解析为 SkillInfo。
 * <p>
 * 扫描模式：
 * <ul>
 *   <li>{@link #scanForSkills} — 递归扫描目录中所有 SKILL.md 和 *.skill.md 文件（用于 bundle/config 目录）</li>
 *   <li>{@link #scanExternalSkillDir} — 扫描外部技能目录，只识别 SKILL.md（用于 .claude/skills 等）</li>
 *   <li>{@link #walkUpForSkills} — 从指定目录向上遍历到根目录，每层检查约定目录</li>
 * </ul>
 * <p>
 * 约定目录常量：
 * - EXTERNAL_DIRS = {".claude", ".agents"} — Claude Code / AgentSkills 标准外部目录
 * - EXTERNAL_SKILL_SUBDIRS = {"skills"} — 外部目录下的技能子目录
 * - AGENTRT_SKILL_SUBDIRS = {"skill", "skills"} — .agentrt 下的技能子目录（兼容单复数）
 * <p>
 * Spring Bean（@Component），注入 SkillFileParser 用于解析发现的 SKILL.md 文件。
 */
@Component
public class SkillScanner {

    private static final Logger log = LoggerFactory.getLogger(SkillScanner.class);

    /** 外部技能目录名称 — Claude Code (.claude) 和 AgentSkills (.agents) 标准 */
    static final String[] EXTERNAL_DIRS = {".claude", ".agents"};
    /** 外部技能子目录名称 — 外部目录下只有 skills 子目录存放技能 */
    static final String[] EXTERNAL_SKILL_SUBDIRS = {"skills"};
    /** Agentrt 技能子目录名称 — .agentrt 下支持 skill（单数）和 skills（复数）两种命名 */
    static final String[] AGENTRT_SKILL_SUBDIRS = {"skill", "skills"};

    /** 技能文件解析器 — 将 SKILL.md 文件解析为 SkillInfo */
    private final SkillFileParser fileParser;

    public SkillScanner(SkillFileParser fileParser) {
        this.fileParser = fileParser;
    }

    /**
     * 递归扫描目录中的所有技能文件 — 匹配 SKILL.md 和 *.skill.md 两种命名模式。
     * <p>
     * 用于 bundle 目录和配置额外路径的扫描，这两种场景下技能文件可以在任意深度。
     * 解析失败的文件记录 warn 日志后跳过，不中断整体扫描。
     *
     * @param dir      扫描根目录（不存在时直接返回）
     * @param bundleId 所属 bundle 标识
     * @param skills   收集解析结果的列表（追加模式）
     */
    public void scanForSkills(Path dir, String bundleId, List<SkillInfo> skills) {
        if (!Files.isDirectory(dir)) return;
        try (var stream = Files.walk(dir)) {
            stream.filter(Files::isRegularFile)
                  .filter(p -> {
                      String name = p.getFileName().toString();
                      // 匹配两种技能文件命名：SKILL.md（标准）和 *.skill.md（非标准）
                      return name.equals("SKILL.md") || name.endsWith(".skill.md");
                  })
                  .forEach(p -> {
                      try {
                          SkillInfo skill = fileParser.loadSkillFile(p, bundleId);
                          skills.add(skill);
                      } catch (SkillErrors.InvalidError e) {
                          // 文件格式无效 → 跳过并记录
                          log.warn("Invalid skill: {}", e.getMessage());
                      } catch (SkillErrors.NameMismatchError e) {
                          // 名称不一致 → 跳过并记录
                          log.warn("Skill name mismatch: {}", e.getMessage());
                      } catch (Exception e) {
                          // 其他意外异常 → 跳过并记录完整堆栈
                          log.warn("Failed to load skill file: {}", p, e);
                      }
                  });
        } catch (IOException e) {
            log.warn("Failed to walk skill directory: {}", dir, e);
        }
    }

    /**
     * 扫描外部技能目录 — 只识别 SKILL.md 文件（不识别 *.skill.md）。
     * <p>
     * 用于 .claude/skills/、.agents/skills/、.agentrt/skill(s)/ 等外部目录，
     * 这些目录约定每个子目录包含一个 SKILL.md 作为技能入口。
     *
     * @param dir    外部技能目录路径（不存在时直接返回）
     * @param source 来源标识（如 "project-.claude"、"global-.agents"、"upward-/path"）
     * @param skills 收集解析结果的列表（追加模式）
     */
    public void scanExternalSkillDir(Path dir, String source, List<SkillInfo> skills) {
        if (!Files.isDirectory(dir)) return;
        try (var stream = Files.walk(dir)) {
            stream.filter(Files::isRegularFile)
                  // 外部目录只识别标准命名 SKILL.md
                  .filter(p -> p.getFileName().toString().equals("SKILL.md"))
                  .forEach(p -> {
                      try {
                          SkillInfo skill = fileParser.loadSkillFile(p, source);
                          skills.add(skill);
                      } catch (SkillErrors.InvalidError e) {
                          log.warn("Invalid skill: {}", e.getMessage());
                      } catch (SkillErrors.NameMismatchError e) {
                          log.warn("Skill name mismatch: {}", e.getMessage());
                      } catch (Exception e) {
                          log.warn("Failed to load skill file: {}", p, e);
                      }
                  });
        } catch (IOException e) {
            log.warn("Failed to scan external skills dir: {}", dir, e);
        }
    }

    /**
     * 从当前目录向上遍历到根目录 — 在每一层目录检查约定技能目录。
     * <p>
     * 检查的目录模式：
     * - {current}/.claude/skills/
     * - {current}/.agents/skills/
     * - {current}/.agentrt/skill/
     * - {current}/.agentrt/skills/
     * <p>
     * 用于在项目中任意位置工作时自动发现项目级技能，无需手动配置路径。
     *
     * @param start  起始目录（通常是当前工作目录 cwd）
     * @param skills 收集解析结果的列表（追加模式）
     */
    public void walkUpForSkills(Path start, List<SkillInfo> skills) {
        Path current = start;
        while (current != null) {
            // 检查 .claude/skills 和 .agents/skills
            for (String extDir : EXTERNAL_DIRS) {
                for (String skillSubdir : EXTERNAL_SKILL_SUBDIRS) {
                    scanExternalSkillDir(current.resolve(extDir).resolve(skillSubdir), "upward-" + current, skills);
                }
            }
            // 检查 .agentrt/skill 和 .agentrt/skills
            for (String skillSubdir : AGENTRT_SKILL_SUBDIRS) {
                scanExternalSkillDir(current.resolve(".agentrt").resolve(skillSubdir), "upward-agentrt-" + current, skills);
            }
            // 到达根目录时退出
            if (current.getParent() == null) break;
            current = current.getParent();
        }
    }
}