package com.winning.ihs.agentrt.core.permiss;

import java.util.ArrayList;
import java.util.List;

/**
 * 权限规则列表 — 对应 TS 端 PermissionSchemas.Ruleset。
 */
public class Ruleset {
    private List<Rule> rules;  // 规则列表

    /** 默认构造器，初始化空规则列表 */
    public Ruleset() {
        this.rules = new ArrayList<>();
    }

    /** 指定规则列表的构造器 */
    public Ruleset(List<Rule> rules) {
        this.rules = rules != null ? rules : new ArrayList<>();  // 防止 null
    }

    public List<Rule> getRules() { return rules; }
    public void setRules(List<Rule> rules) { this.rules = rules; }

    @Override
    public String toString() {
        return "Ruleset{rules=" + rules + "}";
    }
}