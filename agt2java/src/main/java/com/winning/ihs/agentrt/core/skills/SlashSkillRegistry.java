package com.winning.ihs.agentrt.core.skills;

import com.winning.ihs.agentrt.core.skills.SkillInfo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 斜杠技能注册器 — 将技能名称映射为 /skillName 斜杠命令。
 * 技能可通过斜杠命令快速触发。
 * UI 路由层检查用户输入是否以 "/" 开头并匹配斜杠命令，然后自动触发对应技能。
 *
 * 已切换为 SkillInfo，支持 trigger 字段作为斜杠命令别名。
 */
public class SlashSkillRegistry {

    private static final Logger log = LoggerFactory.getLogger(SlashSkillRegistry.class);

    public SlashSkillRegistry() { INSTANCE = this; } // 构造方法 — 初始化全局单例
    public static volatile SlashSkillRegistry INSTANCE; // 全局单例引用

    private final Map<String, SkillInfo> slashCommands = new LinkedHashMap<>(); // 斜杠命令映射

    /** 注册所有已发现的技能为斜杠命令，非隐藏技能映射为 "/名称"；trigger 字段作为别名 */
    public void register(List<SkillInfo> skills) {
        slashCommands.clear();
        for (SkillInfo skill : skills) {
            if (!skill.isHidden()) {
                slashCommands.put("/" + skill.getName(), skill);
                // trigger 别名
                String trigger = skill.getTrigger();
                if (trigger != null && !trigger.isEmpty()) {
                    String triggerSlash = trigger.startsWith("/") ? trigger : "/" + trigger;
                    if (!slashCommands.containsKey(triggerSlash)) {
                        slashCommands.put(triggerSlash, skill);
                    } else {
                        log.warn("Slash command '{}' already registered, skipping trigger alias for skill '{}'",
                                triggerSlash, skill.getName());
                    }
                }
            }
        }
    }

    /** 解析斜杠命令到技能信息 — 找不到时返回 null */
    public SkillInfo resolve(String slashCommand) {
        return slashCommands.get(slashCommand);
    }

    /** 列出所有已注册的斜杠命令名称 */
    public List<String> listSlashCommands() {
        return new ArrayList<>(slashCommands.keySet());
    }

    /** 判断输入是否匹配斜杠技能命令 — 必须以 "/" 开头且在注册表中存在 */
    public boolean isSlashSkill(String input) {
        if (input == null || !input.startsWith("/")) return false;
        return slashCommands.containsKey(input);
    }
}