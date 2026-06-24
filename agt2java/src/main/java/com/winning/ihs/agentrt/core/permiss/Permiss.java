package com.winning.ihs.agentrt.core.permiss;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.permiss.PermissionRequest;
import com.winning.ihs.agentrt.core.permiss.Ruleset;
import com.winning.ihs.agentrt.core.config.AgentRTProp;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 权限管理门面 — 对应 TS 端 permiss/Permiss.ts。
 *
 * TS Permission 是所有权限检查的核心门面：
 * - fromConfig(permission) -> ruleset：从配置构建规则集
 * - evaluate(permission, pattern, ...rulesets) -> Rule：评估权限
 * - disabled(tools, ruleset) -> Set<String>：获取禁用的工具集
 * - ask/reply/list -> 人工审批循环
 *
 * Java 适配：纯静态方法，不使用 DI，不使用 Spring 注解。
 */
public class Permiss {

    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(Permiss.class);

    // ===== fromConfig — 对应 TS 端 Permission.fromConfig =====

    /** 从 AgentRTProperties 构建规则集 — 对应 TS 端 Permission.fromConfig() */
    public static Ruleset fromConfig(AgentRTProp properties) {
        return PermissRules.fromConfig(properties);
    }

    // ===== merge — 对应 TS 端 Permission.merge =====

    /** 合并多个规则集 — 对应 TS 端 Permission.merge() */
    public static Ruleset merge(Ruleset... rulesets) {
        return PermissRules.merge(rulesets);
    }

    // ===== evaluate — 对应 TS 端 Permission.evaluate =====

    /** 评估工具/动作的权限 — 对应 TS 端 Permission.evaluate()。返回最后匹配的 Rule，无匹配时返回默认 "allow" 规则 */
    public static Rule evaluate(String permission, String pattern, Ruleset... rulesets) {
        Rule result = PermissEvaluate.evaluate(permission, pattern, rulesets);
        log.info("evaluate", Map.of("permission", permission, "pattern", pattern, "action", result.getAction()));
        return result;
    }

    // ===== disabled — 对应 TS 端 Permission.disabled =====

    /** 返回禁用的工具名称集合 — 对应 TS 端 Permission.disabled()。当 pattern="*" 且 action="deny" 时该工具被禁用 */
    public static Set<String> disabled(List<String> tools, Ruleset ruleset) {
        return PermissEvaluate.disabled(tools, ruleset);
    }

    // ===== ask/reply — 对应 TS 端 Permission.ask/reply =====

    /** 请求人工审批 — 对应 TS 端 Permission.ask()。对每个 pattern 评估规则集；deny 抛异常，ask 返回待审批请求，allow 继续 */
    public static PermissionRequest ask(PermissionRequest request, Ruleset ruleset) {
        return PermissAskReply.ask(request, ruleset);
    }

    /** 回复待审批的权限请求 — 对应 TS 端 Permission.reply() */
    public static void reply(String requestID, String replyAction, String message) {
        PermissAskReply.reply(requestID, replyAction, message);
    }

    // ===== list — 对应 TS 端 Permission.list =====

    /** 列出所有待审批的权限请求 — 对应 TS 端 Permission.list() */
    public static List<PermissionRequest> list() {
        return PermissAskReply.list();
    }
}