package com.winning.ihs.agentrt.core.permiss;

import com.winning.ihs.agentrt.core.permiss.PermissionRequest;
import com.winning.ihs.agentrt.core.permiss.Rule;
import com.winning.ihs.agentrt.core.permiss.Ruleset;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 权限状态存储 — 对应 TS 端 permiss/PermissStore.ts。
 *
 * TS PermissStore 持久化权限规则和人工审批回复：
 * - approved：通过 "always" 回复添加的永久允许规则
 * - pending：等待人工审批的 ASK 请求
 *
 * Java 适配：静态 ConcurrentHashMap 存储（不使用 @Component、@Autowired）。
 * 可通过 MyBatis 单独添加持久化。
 */
public class PermissStore {

    /** Approved rules from "always" replies -- static ConcurrentHashMap */
    private static final ConcurrentHashMap<String, Ruleset> approvedByProject = new ConcurrentHashMap<>();

    /** Pending requests awaiting human reply -- static ConcurrentHashMap */
    private static final ConcurrentHashMap<String, PermissionRequest> pendingRequests = new ConcurrentHashMap<>();

    /** Approved rules (flat list) for evaluation -- static ConcurrentHashMap */
    private static final List<Rule> approvedRules = new ArrayList<>();

    // ===== Approved rules management =====

    /**
     * Add an approved rule -- mirrors TS PermissionStore (always reply adds to approved).
     */
    public static void addApprovedRule(Rule rule) {
        approvedRules.add(rule);
    }

    /**
     * Get all approved rules as a Ruleset -- mirrors TS PermissionStore.state().approved.
     */
    public static Ruleset getApprovedRules() {
        return new Ruleset(new ArrayList<>(approvedRules));
    }

    // ===== Pending request management =====

    /**
     * Store a pending request -- mirrors TS PermissionStore (pending map).
     */
    public static void storePending(PermissionRequest request) {
        pendingRequests.put(request.getId(), request);
    }

    /**
     * Consume a pending request (get and remove) -- mirrors TS PermissionStore.
     */
    public static PermissionRequest consumePending(String requestID) {
        return pendingRequests.remove(requestID);
    }

    /**
     * Get a pending request without removing -- mirrors TS PermissionStore.
     */
    public static PermissionRequest getPending(String requestID) {
        return pendingRequests.get(requestID);
    }

    /**
     * List all pending requests -- mirrors TS PermissionAskReply.list().
     */
    public static List<PermissionRequest> listPending() {
        return new ArrayList<>(pendingRequests.values());
    }

    // ===== Project-level approved rules =====

    /**
     * Get approved ruleset for a specific project -- mirrors TS PermissionStore (per-project).
     */
    public static Ruleset getApprovedRulesByProject(String projectID) {
        return approvedByProject.getOrDefault(projectID, new Ruleset());
    }

    /**
     * Store approved ruleset for a project -- mirrors TS PermissionStore.
     */
    public static void setApprovedRulesByProject(String projectID, Ruleset ruleset) {
        approvedByProject.put(projectID, ruleset);
    }
}