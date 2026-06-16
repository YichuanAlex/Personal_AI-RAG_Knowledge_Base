package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.loader.RestToolService;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthContext;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthGate;

/** REST 工具说明、分区目录与登录上下文。 */
final class RestPromptBuilder {

    private RestPromptBuilder() {
    }

    static String buildRestUsageBlock() {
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
        int threshold = AgentRTProp.INSTANCE.getRestSearchThreshold();
        if (restToolCount >= threshold) {
            return "\n\n" + RestToolService.INSTANCE.buildPartitionSummary();
        }
        boolean zh = AgentRTProp.INSTANCE.isZh();
        if (zh) {
            return "\n\n<rest_tools>\n"
                    + "Akso REST Catalog 已加载（约 " + restToolCount + " 个操作），工具以 {partition}__{group}__{operationId} 注册。\n"
                    + "请直接调用 tool_key，或使用 rest_status 查看状态。\n"
                    + "</rest_tools>";
        }
        return "\n\n<rest_tools>\n"
                + "Akso REST catalog loaded (~" + restToolCount + " operations). Tools use {partition}__{group}__{operationId}.\n"
                + "Invoke tool_key directly, or use rest_status for health.\n"
                + "</rest_tools>";
    }

    static String buildRestCatalogSummary() {
        if (!ToolDiscoveryPromptSupport.isRestSearchMode()
                || RestToolService.INSTANCE == null
                || !RestToolService.INSTANCE.isActive()) {
            return "";
        }
        return "\n\n" + RestToolService.INSTANCE.buildPartitionCatalogSummary();
    }

    static String buildRestContextBlock() {
        SessionRestAuthContext ctx = SessionRestAuthGate.currentContext();
        if (ctx == null || !ctx.hasValidAuth()) {
            return "";
        }
        StringBuilder sb = new StringBuilder("\n\n<rest-context>\n");
        if (!ctx.getUserCode().isBlank()) {
            sb.append("  userCode: ").append(ctx.getUserCode()).append("\n");
        }
        if (!ctx.getOrgName().isBlank()) {
            sb.append("  orgName: ").append(ctx.getOrgName()).append("\n");
        }
        if (!ctx.getCurrentOrgId().isBlank()) {
            sb.append("  currentOrgId: ").append(ctx.getCurrentOrgId()).append("\n");
        }
        if (!ctx.getHospitalSoid().isBlank()) {
            sb.append("  hospitalSoid: ").append(ctx.getHospitalSoid()).append("\n");
        }
        if (!ctx.getHospitalAreaId().isBlank()) {
            sb.append("  hospitalAreaId: ").append(ctx.getHospitalAreaId()).append("\n");
        }
        sb.append("</rest-context>");
        return sb.toString();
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
}
