package com.winning.ihs.agentrt.base.utils;

import java.util.ArrayList;
import java.util.List;

/**
 * Keybind utility — mirrors TS base/util/Keybind.ts 1:1.
 *
 * TS Keybind provides:
 * - Info: keybind info record (ctrl, meta, shift, super, leader, name)
 * - toString(info): converts info to string format
 * - match(a, b): checks if two keybind infos match
 * - parse(input): parses keybind string into Info array
 *
 * Java adaptation: structural 1:1 alignment using standard Java conventions.
 */
public class Keybind {

    // ===== Info — 快捷键信息记录（对齐 TS Keybind.Info） =====

    public static class Info {
        private boolean ctrl; // Ctrl 修饰键
        private boolean meta;   // meta = alt 修饰键（TS 中为 alt）
        private boolean shift; // Shift 修饰键
        private boolean superKey; // super = Cmd/Win 修饰键（TS 中为 super）
        private boolean leader; // leader 前缀键
        private String name; // 键名

        public Info() { }

        public Info(boolean ctrl, boolean meta, boolean shift, boolean superKey, boolean leader, String name) {
            this.ctrl = ctrl;
            this.meta = meta;
            this.shift = shift;
            this.superKey = superKey;
            this.leader = leader;
            this.name = name != null ? name : "";
        }

        public boolean isCtrl() { return ctrl; }
        public void setCtrl(boolean ctrl) { this.ctrl = ctrl; }
        public boolean isMeta() { return meta; }
        public void setMeta(boolean meta) { this.meta = meta; }
        public boolean isShift() { return shift; }
        public void setShift(boolean shift) { this.shift = shift; }
        public boolean isSuperKey() { return superKey; }
        public void setSuperKey(boolean superKey) { this.superKey = superKey; }
        public boolean isLeader() { return leader; }
        public void setLeader(boolean leader) { this.leader = leader; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name != null ? name : ""; }
    }

    // ===== toString — 将 Info 转为字符串格式（对齐 TS Keybind.toString） =====

    /** 将快捷键 Info 转为人类可读字符串（如 "ctrl+alt+x"、"<leader> ctrl+x"） */
    public static String toString(Info info) {
        List<String> parts = new ArrayList<>();

        if (info.isLeader()) {
            parts.add("<leader>");
        }

        List<String> modifiers = new ArrayList<>();
        if (info.isCtrl()) modifiers.add("ctrl");
        if (info.isMeta()) modifiers.add("alt");
        if (info.isSuperKey()) modifiers.add("super");
        if (info.isShift()) modifiers.add("shift");

        String name = info.getName();
        if (!modifiers.isEmpty() && !name.isEmpty()) {
            // modifiers + name
            parts.add(modifiers.stream().reduce((a, b) -> a + "+" + b).orElse("") + "+" + name);
        } else if (!modifiers.isEmpty()) {
            // only modifiers
            parts.add(modifiers.stream().reduce((a, b) -> a + "+" + b).orElse(""));
        } else if (!name.isEmpty()) {
            // only name
            parts.add(name);
        }

        // Join with space: "<leader>" space "ctrl+alt+shift+x"
        return parts.stream().reduce((a, b) -> a + " " + b).orElse("");
    }

    // ===== match — 判断两个快捷键 Info 是否匹配（对齐 TS Keybind.match） =====

    /** 判断两个快捷键 Info 是否完全匹配（修饰键 + 键名） */
    public static boolean match(Info a, Info b) {
        return a.isCtrl() == b.isCtrl()
                && a.isMeta() == b.isMeta()
                && a.isShift() == b.isShift()
                && a.isSuperKey() == b.isSuperKey()
                && a.isLeader() == b.isLeader()
                && a.getName().equals(b.getName());
    }

    // ===== parse — 将字符串解析为快捷键 Info 数组（对齐 TS Keybind.parse） =====

    /** 已知的修饰键列表 */
    private static final List<String> KNOWN_MODIFIERS = List.of("ctrl", "alt", "meta", "shift", "super");

    /** 解析快捷键字符串为 Info 数组（逗号分隔多个绑定） */
    public static List<Info> parse(String input) {
        if (input == null || input.isEmpty()) return List.of();
        if ("none".equals(input.toLowerCase())) return List.of();

        String[] keybinds = input.split(",");
        List<Info> result = new ArrayList<>();

        for (String keybind : keybinds) {
            String trimmed = keybind.trim().toLowerCase();
            result.add(parseSingle(trimmed));
        }

        return result;
    }

    /** 解析单个快捷键字符串（如 "ctrl+alt+x"、"leader>ctrl+x"） */
    private static Info parseSingle(String keybind) {
        boolean leader = false;

        // Check for <leader> prefix
        if (keybind.startsWith("<leader>")) {
            leader = true;
            keybind = keybind.substring("<leader>".length()).trim();
        }

        // Split by + to get modifiers and key name
        String[] parts = keybind.split("\\+");
        boolean ctrl = false;
        boolean meta = false;
        boolean shift = false;
        boolean superKey = false;
        String name = "";

        for (String part : parts) {
            String p = part.trim();
            if ("ctrl".equals(p)) ctrl = true;
            else if ("alt".equals(p) || "meta".equals(p)) meta = true;
            else if ("shift".equals(p)) shift = true;
            else if ("super".equals(p)) superKey = true;
            else name = p;
        }

        return new Info(ctrl, meta, shift, superKey, leader, name);
    }
}