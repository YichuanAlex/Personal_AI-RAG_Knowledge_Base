package com.winning.ihs.agentrt.mcp.tfs;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Map;

public final class TfsJson {

    private static final ObjectMapper OM = new ObjectMapper();

    private TfsJson() {
    }

    public static String dump(Object payload) {
        try {
            return OM.writerWithDefaultPrettyPrinter().writeValueAsString(payload);
        } catch (Exception e) {
            return String.valueOf(payload);
        }
    }

    public static String err(String message) {
        return dump(Map.of("ok", false, "error", message));
    }

    public static ObjectMapper mapper() {
        return OM;
    }
}
