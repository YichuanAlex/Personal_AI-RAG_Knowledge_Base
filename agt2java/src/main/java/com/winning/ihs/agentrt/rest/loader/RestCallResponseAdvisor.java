package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.rest.model.RestOperation;

import java.util.Map;

/** rest_call 响应增强 — 空结果时给 Agent 可操作的诊断提示 */
public final class RestCallResponseAdvisor {

    private RestCallResponseAdvisor() {}

    public static String advise(String rawResponse, RestOperation op, Map<String, Object> args) {
        if (rawResponse == null || rawResponse.startsWith("HTTP ") || rawResponse.startsWith("Error")) {
            return rawResponse;
        }
        if (!RestSchemaSupport.looksLikeEmptySuccess(rawResponse)) {
            return rawResponse;
        }
        StringBuilder hint = new StringBuilder(rawResponse.trim());
        hint.append("\n\n_agentHint: success=true 但 data 为空数组。");
        if (op.requestBody() != null && !op.requestBody().tenancyFields().isEmpty()) {
            hint.append(" 该接口 tenancy 字段 ")
                    .append(op.requestBody().tenancyFields())
                    .append(" 会在 rest_call 时自动注入到 body 及嵌套 DTO；若仍为空，请检查会话 rest-context 是否已登录且 hospitalSOID 正确。");
        } else {
            hint.append(" 请用 rest_help 查看 required 字段，确认分页/筛选参数是否完整。");
        }
        if (op.requestBody() != null && op.requestBody().hasProperties()) {
            hint.append(" body 可用字段: ").append(op.requestBody().properties().keySet()).append("。");
        }
        if (args != null && !args.isEmpty()) {
            hint.append(" 本次 arguments=").append(args).append("。");
        }
        return hint.toString();
    }
}
