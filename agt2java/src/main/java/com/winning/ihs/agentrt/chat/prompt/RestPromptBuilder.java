package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.rest.loader.RestToolService;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthContext;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthGate;

/** REST 工具说明、分区目录与登录上下文。 */
final class RestPromptBuilder {

    static final InventorySegment INVENTORY = new InventorySegment();
    static final UsageSegment USAGE = new UsageSegment();
    static final ContextSegment CONTEXT = new ContextSegment();

    private RestPromptBuilder() {
    }

    static String buildRestInventoryBlock(AgentInfo agent) {
        return INVENTORY.buildOrEmpty(new SysPromptContext(null, null, null, agent));
    }

    static String buildRestUsageBlock() {
        return USAGE.buildOrEmpty(SysPromptContext.empty());
    }

    static String buildRestUsageSummary() {
        return USAGE.buildUsageSummary();
    }

    static String buildRestContextBlock() {
        return CONTEXT.buildOrEmpty(SysPromptContext.empty());
    }

    static boolean isRestCatalogAvailable() {
        if (!SessionRestAuthGate.isRestAvailableForCurrentSession()) {
            return false;
        }
        if (RestToolService.INSTANCE == null || !RestToolService.INSTANCE.isActive()) {
            return false;
        }
        return RestToolService.INSTANCE.getEstimatedToolCount() > 0;
    }

    /** {@code <rest_inventory>} — 可调用 REST 分区目录；具体接口名用 {@code rest_list_tools}。 */
    static final class InventorySegment extends AbsSysPromptBuilder {

        InventorySegment() {
            super("rest-inventory");
        }

        @Override
        public String build(SysPromptContext ctx) {
            AgentInfo agent = ctx.agent();
            if (!isRestCatalogAvailable() || RestToolService.INSTANCE == null) {
                return "";
            }
            String briefList = RestToolService.INSTANCE.formatPartitionBriefList();
            if (briefList.isBlank()) {
                return "";
            }
            int partitionCount = RestToolService.INSTANCE.listCallablePartitions().size();
            int opTotal = RestToolService.INSTANCE.getEstimatedToolCount();
            StringBuilder sb = new StringBuilder("\n\n<rest_inventory>\n");
            if (zh()) {
                sb.append("本块为 REST **分区目录**（非接口全名列表）。\n");
                sb.append("- 问有哪些 REST 分区/Akso 服务 → 读本块；\n");
                sb.append("- 问某分区有多少/哪些接口 → rest_list_tools(partition=分区 code)；\n");
                sb.append("- Catalog 状态 → rest_status；\n");
                sb.append("- 执行 → ");
                if (ToolSearchPromptSupport.isUnifiedToolSearchActive(agent)) {
                    sb.append("tool_search(family=rest) + rest_call。\n");
                } else {
                    sb.append("直接调用 tool_key。\n");
                }
                sb.append(String.format("汇总：%d 个可调用分区，约 %d 个 REST 操作（catalog 估算）。\n\n", partitionCount, opTotal));
            } else {
                sb.append("REST partition **inventory** (not full operation names).\n");
                sb.append("- Which partitions exist → read this block;\n");
                sb.append("- Operation count/names for one partition → rest_list_tools(partition=code);\n");
                sb.append("- Catalog status → rest_status;\n");
                sb.append("- Execute → ");
                if (ToolSearchPromptSupport.isUnifiedToolSearchActive(agent)) {
                    sb.append("tool_search(family=rest) + rest_call.\n");
                } else {
                    sb.append("invoke tool_key directly.\n");
                }
                sb.append(String.format("Summary: %d callable partition(s), ~%d REST operations (catalog estimate).\n\n",
                        partitionCount, opTotal));
            }
            sb.append(briefList);
            sb.append("\n</rest_inventory>");
            return sb.toString();
        }
    }

    /** {@code <rest_tools>} / {@code <rest_usage>} — direct 或 search 模式用法。 */
    static final class UsageSegment extends AbsSysPromptBuilder {

        UsageSegment() {
            super("rest-usage");
        }

        @Override
        public String build(SysPromptContext ctx) {
            if (!SessionRestAuthGate.isRestAvailableForCurrentSession()) {
                return "";
            }
            if (RestToolService.INSTANCE == null || !RestToolService.INSTANCE.isActive()) {
                return "";
            }
            int restToolCount = RestToolService.INSTANCE.getEstimatedToolCount();
            if (restToolCount <= 0) {
                return "";
            }
            int threshold = com.winning.ihs.agentrt.core.config.AgentRTProp.INSTANCE.getRestSearchThreshold();
            if (restToolCount >= threshold) {
                return "\n\n" + RestToolService.INSTANCE.buildRestUsagePromptBlock();
            }
            if (zh()) {
                return "\n\n<rest_tools>\n"
                        + "Akso REST Catalog 已加载（约 " + restToolCount + " 个操作），工具以 {partition}__{group}__{operationId} 注册。\n"
                        + "请直接调用 tool_key；分区目录见 <rest_inventory>，某分区接口列表见 rest_list_tools。\n"
                        + "</rest_tools>";
            }
            return "\n\n<rest_tools>\n"
                    + "Akso REST catalog loaded (~" + restToolCount + " operations). Tools use {partition}__{group}__{operationId}.\n"
                    + "Invoke tool_key directly; see <rest_inventory> and rest_list_tools(partition).\n"
                    + "</rest_tools>";
        }

        String buildUsageSummary() {
            if (!ToolSearchPromptSupport.isRestSearchMode()
                    || RestToolService.INSTANCE == null
                    || !RestToolService.INSTANCE.isActive()) {
                return "";
            }
            return "\n\n" + RestToolService.INSTANCE.buildRestUsagePromptBlock();
        }
    }

    /** {@code <rest-context>} — 当前会话 REST 登录上下文。 */
    static final class ContextSegment extends AbsSysPromptBuilder {

        ContextSegment() {
            super("rest-context");
        }

        @Override
        public String build(SysPromptContext ctx) {
            SessionRestAuthContext auth = SessionRestAuthGate.currentContext();
            if (auth == null || !auth.hasValidAuth()) {
                return "";
            }
            StringBuilder sb = new StringBuilder("\n\n<rest-context>\n");
            if (!auth.getUserCode().isBlank()) {
                sb.append("  userCode: ").append(auth.getUserCode()).append("\n");
            }
            if (!auth.getOrgName().isBlank()) {
                sb.append("  orgName: ").append(auth.getOrgName()).append("\n");
            }
            if (!auth.getCurrentOrgId().isBlank()) {
                sb.append("  currentOrgId: ").append(auth.getCurrentOrgId()).append("\n");
            }
            if (!auth.getHospitalSoid().isBlank()) {
                sb.append("  hospitalSoid: ").append(auth.getHospitalSoid()).append("\n");
            }
            if (!auth.getHospitalAreaId().isBlank()) {
                sb.append("  hospitalAreaId: ").append(auth.getHospitalAreaId()).append("\n");
            }
            sb.append("</rest-context>");
            return sb.toString();
        }
    }
}
