package com.winning.ihs.agentrt.core.permiss;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.utils.Identifier;
import com.winning.ihs.agentrt.core.permiss.PermissEvaluate.WildcardMatch;
import com.winning.ihs.agentrt.core.permiss.PermissionDeniedError;
import com.winning.ihs.agentrt.core.permiss.PermissionRejectedError;
import com.winning.ihs.agentrt.core.permiss.PermissionCorrectedError;
import com.winning.ihs.agentrt.core.permiss.PermissionRequest;
import com.winning.ihs.agentrt.core.permiss.Ruleset;
import com.winning.ihs.agentrt.core.permiss.Rule;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 权限询问与回复 — 对应 TS 端 permiss/PermissAskReply.ts。
 *
 * TS PermissionAskReply 处理：
 * - ask：对每个 pattern 评估规则，deny 抛异常，ask 创建待审批请求
 * - reply：处理 once/always/reject，always 写入已批准规则
 * - list：返回待审批请求列表
 *
 * Java 适配：使用 PermissStore 管理状态的纯静态方法。
 */
public class PermissAskReply {

    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(PermissAskReply.class);

    /**
     * Ask for human approval -- mirrors TS PermissionAskReply.ask().
     * For each pattern, evaluate against rulesets:
     * - deny -> throw PermissionDeniedError
     * - ask -> store pending request in PermissStore, return the request
     * - allow -> continue to next pattern
     */
    public static PermissionRequest ask(PermissionRequest request, Ruleset ruleset) {
        Ruleset approved = PermissStore.getApprovedRules();

        for (String pattern : request.getPatterns()) {
            Rule rule = PermissEvaluate.evaluate(
                    request.getPermission(),
                    pattern,
                    ruleset,
                    approved
            );

            log.info("evaluated", Map.of("permission", request.getPermission(), "pattern", pattern, "action", rule.getAction()));

            if ("deny".equals(rule.getAction())) {
                // Collect relevant deny rules for the error message
                Ruleset denyRules = new Ruleset(new ArrayList<>());
                for (Rule r : ruleset.getRules()) {
                    if (WildcardMatch.matches(request.getPermission(), r.getPermission())) {
                        denyRules.getRules().add(r);
                    }
                }
                throw new PermissionDeniedError(denyRules);
            }

            if ("ask".equals(rule.getAction())) {
                // Generate ID if not set
                if (request.getId() == null || request.getId().isEmpty()) {
                    request.setId(Identifier.ascending("permission"));
                }
                PermissStore.storePending(request);
                return request;
            }

            // "allow" -> continue to next pattern
        }

        // All patterns allowed, no pending request needed
        return null;
    }

    /**
     * Reply to a pending permission request -- mirrors TS PermissionAskReply.reply().
     * Handles: once (resolve), always (add to approved, cascade resolve), reject (reject + cascade).
     */
    public static void reply(String requestID, String replyAction, String message) {
        PermissionRequest existing = PermissStore.consumePending(requestID);
        if (existing == null) return;

        if ("reject".equals(replyAction)) {
            // Reject with optional feedback
            if (message != null && !message.isEmpty()) {
                throw new PermissionCorrectedError(message);
            } else {
                throw new PermissionRejectedError();
            }
        }

        if ("once".equals(replyAction)) {
            // Allow this one time only
            log.info("reply once", Map.of("requestID", requestID));
            return;
        }

        if ("always".equals(replyAction)) {
            // Add to approved rules
            for (String pattern : existing.getAlways()) {
                Rule approvedRule = new Rule();
                approvedRule.setPermission(existing.getPermission());
                approvedRule.setPattern(pattern);
                approvedRule.setAction("allow");
                PermissStore.addApprovedRule(approvedRule);
            }
            log.info("reply always", Map.of("requestID", requestID, "permission", existing.getPermission()));
        }
    }

    /**
     * List all pending permission requests -- mirrors TS PermissionAskReply.list().
     */
    public static List<PermissionRequest> list() {
        return PermissStore.listPending();
    }
}