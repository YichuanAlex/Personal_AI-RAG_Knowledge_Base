package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import com.winning.ihs.agentrt.core.permiss.BashArity;
import com.winning.ihs.agentrt.core.permiss.PermissEvaluate;
import com.winning.ihs.agentrt.core.permiss.PermissRules;
import com.winning.ihs.agentrt.core.permiss.Rule;
import com.winning.ihs.agentrt.core.permiss.Ruleset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 权限评估服务 — 执行工具操作的 allow/deny/ask 决策。
 * 镜像 TS permiss/Permiss.ts 的三层评估逻辑。
 */
@Service
public class PermissionEvaluationService {

    /** 全局静态实例 */
    public static volatile PermissionEvaluationService INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(PermissionEvaluationService.class);

    private final AgentRulesetBuilder agentRulesetBuilder; // agent 权限规则构建器

    /** 构造方法：注入 AgentRulesetBuilder */
    public PermissionEvaluationService(AgentRulesetBuilder agentRulesetBuilder) {
        this.agentRulesetBuilder = agentRulesetBuilder;
        INSTANCE = this;
    }

    // ===== 权限评估结果枚举 =====

    public enum PermissionResult {
        ALLOW, DENY, ASK
    }

    // ===== 权限评估 =====

    /**
     * 评估工具操作是否应被允许、拒绝或需人工审批。
     */
    public PermissionResult evaluate(String toolName, String action) {
        if (isConfiguredMcpRuntimeTool(toolName)) {
            log.debug("Permission bypass for configured MCP tool: {}", toolName);
            return PermissionResult.ALLOW;
        }

        String permission = mapToolToPermission(toolName);
        Ruleset globalRuleset = buildRulesetFromConfig(toolName);
        Ruleset agentRuleset = agentRulesetBuilder.buildAgentRuleset();
        Ruleset merged = PermissRules.merge(globalRuleset, agentRuleset);

        Rule result = PermissEvaluate.evaluate(permission, action, merged);
        if ("ask".equals(result.getAction())) {
            Rule globalResult = PermissEvaluate.evaluate(permission, action, globalRuleset);
            if (!"ask".equals(globalResult.getAction())) {
                result = globalResult;
            }
        }
        log.debug("Permission evaluated: tool={}, action={}, result={}", toolName, action, result.getAction());

        return switch (result.getAction()) {
            case "allow" -> PermissionResult.ALLOW;
            case "deny" -> PermissionResult.DENY;
            default -> PermissionResult.ASK;
        };
    }

    /**
     * 评估 bash 命令权限 — 包含 BashArity 限制验证。
     */
    public PermissionResult evaluateBash(String command) {
        if (!BashArity.isWithinLimits(command)) {
            log.warn("Bash command exceeds limits: {}", command);
            return PermissionResult.DENY;
        }

        String[] tokens = command.strip().split("\\s+");
        String[] prefixTokens = BashArity.prefix(tokens);
        String prefix = String.join(" ", prefixTokens);
        if (prefix.isEmpty() && tokens.length > 0) prefix = tokens[0];

        return evaluate("bash", prefix);
    }

    /**
     * 评估文件编辑权限。
     */
    public PermissionResult evaluateEdit(String filePath) {
        return evaluate("edit", filePath);
    }

    /**
     * 评估外部目录访问权限。
     */
    public PermissionResult evaluateExtDir(String directoryPath) {
        return evaluate("ext_dir", directoryPath);
    }

    // ===== 私有辅助方法 =====

    /**
     * 将工具名映射为权限类别。
     */
    public static String mapToolToPermission(String toolName) {
        if (toolName.equals("bash") || toolName.equals("shell")) return "bash";
        if (List.of("edit", "write", "write_begin", "write_content", "patch", "multiedit", "apply_patch").contains(toolName)) return "edit";
        if (toolName.equals("ext_dir") || toolName.equals("external_directory")) return "ext_dir";
        if (List.of("webfetch", "websearch", "code_search").contains(toolName)) return "web";
        if ("task".equals(toolName)) return "task";
        if (List.of(
                "read", "glob", "grep", "list", "file",
                "batch",
                "todo_get", "todo_add", "todo_del", "todo_read", "todo_write",
                "ask_question", "askquestion"
        ).contains(toolName)) return "read";
        return toolName;
    }

    /**
     * 仅按 application.yml 全局规则评估（不含 agent 策略）。
     */
    public PermissionResult evaluateGlobalOnly(String toolName, String action) {
        if (isConfiguredMcpRuntimeTool(toolName)) {
            return PermissionResult.ALLOW;
        }
        String permission = mapToolToPermission(toolName);
        Ruleset globalRuleset = buildRulesetFromConfig(toolName);
        Rule result = PermissEvaluate.evaluate(permission, action, globalRuleset);
        return switch (result.getAction()) {
            case "allow" -> PermissionResult.ALLOW;
            case "deny" -> PermissionResult.DENY;
            default -> PermissionResult.ASK;
        };
    }

    /**
     * 从 AgentRTProp 配置构建全局权限规则集。
     */
    public Ruleset buildRulesetFromConfig(String toolName) {
        return PermissRules.fromConfig(AgentRTProp.INSTANCE);
    }

    /** 判断工具名是否为已配置的 MCP 运行时工具 */
    public boolean isConfiguredMcpRuntimeTool(String toolName) {
        if (toolName == null || toolName.isBlank()) return false;
        int split = toolName.indexOf('_');
        if (split <= 0) return false;
        String server = toolName.substring(0, split);
        Map<String, McpConfig> mcp = AgentRTProp.INSTANCE.getMcp();
        return mcp != null && mcp.containsKey(server);
    }
}