package com.winning.ihs.agentrt.core.skills;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 斜杠技能注册器 — 将技能名称映射为 /skillName 斜杠命令。
 * 技能可通过斜杠命令快速触发。
 * UI 路由层检查用户输入是否以 "/" 开头并匹配斜杠命令，然后自动触发对应技能。
 */
public class SlashSkillRegistry {

    public SlashSkillRegistry() { INSTANCE = this; } // 构造方法 — 初始化全局单例
    public static volatile SlashSkillRegistry INSTANCE; // 全局单例引用

    private final Map<String, SkillService.SkillInfo> slashCommands = new LinkedHashMap<>(); // 斜杠命令映射

    /** 注册所有已发现的技能为斜杠命令，非隐藏技能映射为 "/名称" */
    public void register(List<SkillService.SkillInfo> skills) {
        slashCommands.clear();
        for (SkillService.SkillInfo skill : skills) {
            if (!skill.hidden) {
                slashCommands.put("/" + skill.name, skill);
            }
        }
    }

    /** 解析斜杠命令到技能信息 — 找不到时返回 null */
    public SkillService.SkillInfo resolve(String slashCommand) {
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