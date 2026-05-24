package com.winning.ihs.agentrt.core.acproto;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import java.util.Map;


/**
 * Request handler for ACP — mirrors TS agent/acproto/AcprotoHandler.ts 1:1.
 */
public class AcprotoHandler {
    private static final Logger log = LoggerFactory.getLogger(AcprotoHandler.class);

    /** 处理 ACP 请求 */
    public AcprotoSchemas.AcprotoResponse handle(AcprotoSchemas.AcprotoRequest request) {
        log.info("ACP handler processing request: type={}", request.getType());
        return AcprotoSchemas.AcprotoResponse.builder()
                .type(request.getType() + ".result")
                .payload(null)
                .error(null)
                .build();
    }
}
