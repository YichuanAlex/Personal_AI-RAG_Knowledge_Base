package com.winning.ihs.agentrt.rest.loader;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** 从 JWT payload 提取 exp（不做签名校验，仅用于过期判断） */
final class RestAuthJwtHelper {

    private static final ObjectMapper JSON = new ObjectMapper();

    private RestAuthJwtHelper() {}

    static Long parseExpireEpochMs(String bearerToken) {
        if (bearerToken == null || bearerToken.isBlank()) {
            return null;
        }
        String raw = bearerToken.trim();
        if (raw.regionMatches(true, 0, "Bearer ", 0, 7)) {
            raw = raw.substring(7).trim();
        }
        int dot = raw.indexOf('.');
        if (dot < 0) {
            return null;
        }
        int second = raw.indexOf('.', dot + 1);
        if (second < 0) {
            return null;
        }
        try {
            String payloadB64 = raw.substring(dot + 1, second);
            byte[] decoded = Base64.getUrlDecoder().decode(padBase64(payloadB64));
            JsonNode node = JSON.readTree(new String(decoded, StandardCharsets.UTF_8));
            JsonNode exp = node.get("exp");
            if (exp != null && exp.isNumber()) {
                return exp.longValue() * 1000L;
            }
            JsonNode validExpire = node.get("validExpireTime");
            if (validExpire != null && validExpire.isNumber()) {
                return validExpire.longValue();
            }
        } catch (Exception ignored) {
            return null;
        }
        return null;
    }

    private static String padBase64(String s) {
        int mod = s.length() % 4;
        if (mod == 0) {
            return s;
        }
        return s + "====".substring(mod);
    }
}
