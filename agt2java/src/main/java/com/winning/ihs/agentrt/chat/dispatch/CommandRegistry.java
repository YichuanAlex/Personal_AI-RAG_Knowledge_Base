package com.winning.ihs.agentrt.chat.dispatch;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.sess.state.Preset;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 命令注册中心 — 管理内置命令和自定义命令的定义与查询。
 *
 * 从 PromptCommand.java 提取：BUILTIN_COMMANDS、customCommands、
 * registerCommand()、getCommand()、listCommands()、CommandDefinition、CommandDefinitionBuilder。
 */
public class CommandRegistry {

    private static final Logger log = LoggerFactory.getLogger(CommandRegistry.class);

    /** 内置命令定义 — 对应 TS Preset.Default { INIT, REVIEW } */
    static final Map<String, CmdDefintion> BUILTIN_COMMANDS = Map.of(
            "init", CmdDefintion.builder()
                    .name("init")
                    .description("create/update AGENTS.md")
                    .source("command")
                    .template("Create or update the AGENTS.md file for this project based on the current codebase.")
                    .hints(List.of())
                    .build(),
            "review", CmdDefintion.builder()
                    .name("review")
                    .description("review changes [commit|branch|pr], defaults to uncommitted")
                    .source("command")
                    .template("Review the changes in this project. Focus on code quality, bugs, and improvements.")
                    .subtask(true)
                    .hints(List.of())
                    .build()
    );

    /** 自定义命令注册表 — 对应 TS config.command entries */
    private static final Map<String, CmdDefintion> customCommands =
            new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * 注册自定义命令 — 对应 TS config.command[name] entries。
     *
     * @param def 命令定义
     */
    public static void registerCommand(CmdDefintion def) {
        customCommands.put(def.getName(), def);
        log.info("command registered", Map.of("name", def.getName()));
    }

    /**
     * 按名称获取命令定义 — 对应 TS Preset.get(name)。
     *
     * 查找顺序：自定义命令 → 内置命令 → Preset 注册表。
     *
     * @param name 命令名称（如 "init"、"review"、"/commit"）
     * @return CommandDefinition，未找到返回 null
     */
    public static CmdDefintion getCommand(String name) {
        String cleanName = name.startsWith("/") ? name.substring(1) : name;

        CmdDefintion custom = customCommands.get(cleanName);
        if (custom != null) return custom;

        CmdDefintion builtin = BUILTIN_COMMANDS.get(cleanName);
        if (builtin != null) return builtin;

        Preset preset = new Preset(cleanName);
        if (preset.getName() != null) {
            return CmdDefintion.builder()
                    .name(preset.getName())
                    .description(preset.getDescription())
                    .agent(preset.getAgent())
                    .model(preset.getModel())
                    .template(preset.getPrompt())
                    .source("command")
                    .build();
        }

        return null;
    }

    /**
     * 列出所有可用命令 — 对应 TS Preset.list()。
     *
     * @return 所有命令定义列表（内置 + 自定义）
     */
    public static List<CmdDefintion> listCommands() {
        List<CmdDefintion> all = new ArrayList<>();
        all.addAll(BUILTIN_COMMANDS.values());
        all.addAll(customCommands.values());
        return all;
    }
}

