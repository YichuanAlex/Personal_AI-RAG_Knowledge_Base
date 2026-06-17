package com.winning.ihs.agentrt.rest.loader;

import java.util.regex.Pattern;

/** 从用户 query 识别 REST 显式意图 */
public final class RestSearchIntent {

    private static final Pattern EXPLICIT_REST = Pattern.compile(
            "(?i)(用\\s*rest|rest\\s*接口|rest\\s*api|akso\\s*rest|winex\\s*rest|调用\\s*rest)");

    private RestSearchIntent() {}

    public static boolean detectExplicitRest(String query) {
        return query != null && EXPLICIT_REST.matcher(query).find();
    }
}
