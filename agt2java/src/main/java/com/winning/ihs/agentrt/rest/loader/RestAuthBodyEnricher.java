package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.rest.model.RestOperation;

/** 为 REST 请求体自动注入租户上下文 — 对齐 MDT CommonTool 的 hospitalSOID/soid */
public final class RestAuthBodyEnricher {

    private RestAuthBodyEnricher() {}

    public static String enrich(String bodyJson, boolean bodyMethod, String path) throws Exception {
        return enrich(bodyJson, bodyMethod, path, null, null);
    }

    public static String enrich(String bodyJson, boolean bodyMethod, String path,
                                SessionRestAuthContext sessionAuth) throws Exception {
        return enrich(bodyJson, bodyMethod, path, sessionAuth, null);
    }

    public static String enrich(String bodyJson, boolean bodyMethod, String path,
                                SessionRestAuthContext sessionAuth,
                                RestOperation operation) throws Exception {
        return RestSchemaSupport.enrichBodyJson(bodyJson, bodyMethod, operation, sessionAuth);
    }
}
