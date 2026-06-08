package com.winning.ihs.agentrt.core.skills;

import com.winning.ihs.agentrt.core.skills.SkillInfo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
    * 斜杠技能注册器 — 将技能映射为 /skillName 斜杠命令，支持 trigger 别名
    * <p>
    * <b>注册规则：</b>
    * <ul>
    * <li>每个非隐藏技能注册 "/名称" 为主命令</li>
    * <li>若技能有 trigger 字段（如 "/mdt"），额外注册为别名</li>
    * <li>trigger 自动补全 "/" 前缀（"mdt" → "/mdt"）</li>
    * <li>冲突检测：已注册的命令不会被后续 trigger 覆盖，记录 warn 日志</li>
    * <li>隐藏技能（hidden=true）不注册任何斜杠命令</li>
    * </ul>
    * <p>
    * <b>使用场景：</b>
    * UI 路由层检查用户输入是否以 "/" 开头，调用 {@link #isSlashSkill} 判断是否匹配
    * 再通过 {@link #resolve} 获取对应 SkillInfo 并自动触发 SkillTool 加载
    * <p>
    * 全局单例（volatile INSTANCE），由 SkillService.listSkills() 扫描完成后调用 {@link #register}
 */
public class SlashSkillRegistry {

    private static final Logger log = LoggerFactory.getLogger(SlashSkillRegistry.class);

    /** 构造方法 — 初始化全局单例引用 */
    public SlashSkillRegistry() { INSTANCE = this; }
    /** 全局单例引用 — volatile 保证多线程可见性，供 UI 路由层等非 Spring 组件访问 */
    public static volatile SlashSkillRegistry INSTANCE;

    /**
        * 斜杠命令映射 — 键为 "/命令名"，值为对应的 SkillInfo；使用 LinkedHashMap 保持注册顺序
        * <p>
        * 线程安全说明：register() 仅在启动时和 invalidateCache() 后由单线程调用
        * resolve()/isSlashSkill() 在运行时只读访问。当前使用 LinkedHashMap 是安全的
        * 如果未来支持运行时动态注册，需改用 ConcurrentHashMap
     */
    private final Map<String, SkillInfo> slashCommands = new LinkedHashMap<>();

    /**
        * 注册所有已发现的技能为斜杠命令 — 每次调用先清空旧注册，再全量重建
        * <p>
        * 注册逻辑：
        * <ol>
        * <li>跳过 hidden=true 的技能</li>
        * <li>注册主命令："/技能名称" → SkillInfo</li>
        * <li>注册 trigger 别名：自动补 "/" 前缀，冲突时跳过并记录 warn</li>
        * </ol>
        * @param skills 全量技能列表（通常由 SkillService.listSkills() 提供）
     */
    public void register(List<SkillInfo> skills) {
        slashCommands.clear();  // 全量重建，先清空
        for (SkillInfo skill : skills) {
            if (!skill.isHidden()) {
                // 主命令："/技能名称"
                slashCommands.put("/" + skill.getName(), skill);
                // trigger 别名注册
                String trigger = skill.getTrigger();
                if (trigger != null && !trigger.isEmpty()) {
                    // 自动补全 "/" 前缀
                    String triggerSlash = trigger.startsWith("/") ? trigger : "/" + trigger;
                    if (!slashCommands.containsKey(triggerSlash)) {
                        slashCommands.put(triggerSlash, skill);
                    } else {
                        // 冲突：此斜杠命令已被其他技能注册
                        log.warn("Slash command '{}' already registered, skipping trigger alias for skill '{}'",
                                triggerSlash, skill.getName());
                    }
                }
            }
        }
    }

    /**
        * 解析斜杠命令到技能信息 — 精确匹配注册表中的命令键
        * @param slashCommand 斜杠命令（如 "/mdt"、"/agentrt-devctl"）
        * @return 匹配的 SkillInfo；未注册时返回 null
     */
    public SkillInfo resolve(String slashCommand) {
        return slashCommands.get(slashCommand);
    }

    /**
        * 列出所有已注册的斜杠命令名称 — 包含主命令和 trigger 别名
        * @return 斜杠命令列表（如 ["/agentrt-devctl", "/devctl", "/mdt-admission", "/mdt"]）
     */
    public List<String> listSlashCommands() {
        return new ArrayList<>(slashCommands.keySet());
    }

    /**
        * 判断用户输入是否匹配已注册的斜杠技能命令
        * <p>
        * 判断条件：输入非 null + 以 "/" 开头 + 在注册表中存在精确匹配
        * @param input 用户输入文本
        * @return true 表示匹配斜杠命令，应触发技能加载
     */
    public boolean isSlashSkill(String input) {
        if (input == null || !input.startsWith("/")) return false;
        return slashCommands.containsKey(input);
    }
}