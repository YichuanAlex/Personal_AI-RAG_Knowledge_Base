package com.winning.ihs.agentrt.mcp.tfs;

@FunctionalInterface
interface TfsMcpCall {
    Object run() throws Exception;
}

final class TfsMcpSupport {

    private TfsMcpSupport() {
    }

    static String exec(TfsMcpCall call) {
        try {
            return TfsJson.dump(call.run());
        } catch (Exception e) {
            return TfsJson.err(e.getMessage() == null ? e.getClass().getName() : e.getMessage());
        }
    }
}
