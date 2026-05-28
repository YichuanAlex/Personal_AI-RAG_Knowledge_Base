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
 * Skill 目录扫描器 — 遍历目录树发现 SKILL.md 文件。
 * 使用 SkillFileParser 解析，收集 SkillInfo。
 */
@Component
public class SkillScanner {

    private static final Logger log = LoggerFactory.getLogger(SkillScanner.class);

    /** 外部技能目录名称 (.claude, .agents) */
    static final String[] EXTERNAL_DIRS = {".claude", ".agents"};
    /** 外部技能子目录名称 (skills) */
    static final String[] EXTERNAL_SKILL_SUBDIRS = {"skills"};
    /** Agentrt 技能子目录名称 (skill, skills) */
    static final String[] AGENTRT_SKILL_SUBDIRS = {"skill", "skills"};

    private final SkillFileParser fileParser;

    public SkillScanner(SkillFileParser fileParser) {
        this.fileParser = fileParser;
    }

    /**
     * 递归扫描目录中的所有 skill 文件。
     */
    public void scanForSkills(Path dir, String bundleId, List<SkillInfo> skills) {
        if (!Files.isDirectory(dir)) return;
        try (var stream = Files.walk(dir)) {
            stream.filter(Files::isRegularFile)
                  .filter(p -> {
                      String name = p.getFileName().toString();
                      return name.equals("SKILL.md") || name.endsWith(".skill.md");
                  })
                  .forEach(p -> {
                      try {
                          SkillInfo skill = fileParser.loadSkillFile(p, bundleId);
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
            log.warn("Failed to walk skill directory: {}", dir, e);
        }
    }

    /**
     * 扫描外部技能目录 (.claude/skills/ 等)
     */
    public void scanExternalSkillDir(Path dir, String source, List<SkillInfo> skills) {
        if (!Files.isDirectory(dir)) return;
        try (var stream = Files.walk(dir)) {
            stream.filter(Files::isRegularFile)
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
     * 从当前目录向上遍历到根目录，在每一层目录检查 .claude/skills/、.agents/skills/、.agentrt/skill(s)/ 目录
     */
    public void walkUpForSkills(Path start, List<SkillInfo> skills) {
        Path current = start;
        while (current != null) {
            for (String extDir : EXTERNAL_DIRS) {
                for (String skillSubdir : EXTERNAL_SKILL_SUBDIRS) {
                    scanExternalSkillDir(current.resolve(extDir).resolve(skillSubdir), "upward-" + current, skills);
                }
            }
            for (String skillSubdir : AGENTRT_SKILL_SUBDIRS) {
                scanExternalSkillDir(current.resolve(".agentrt").resolve(skillSubdir), "upward-agentrt-" + current, skills);
            }
            if (current.getParent() == null) break;
            current = current.getParent();
        }
    }
}