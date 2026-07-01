package com.winning.ihs.agentic.modules.auth.pmis;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentic.modules.auth.config.PmisProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * PMIS LBREST 客户端 — 移植 ChatBI {@code PmisRest.ts}。
 */
@Component
public class PmisRestClient {

    private static final Logger log = LoggerFactory.getLogger(PmisRestClient.class);
    private static final String LB_URL_PREFIX = "/service/LBREST";
    private static final String CODE_SESSION_TIMEOUT = "-2";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final PmisProperties props;
    private final HttpClient httpClient;
    private volatile String liveBosSessionId;

    public PmisRestClient(PmisProperties props) {
        this.props = props;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    public AdLoginResult adLogin(String userId, String plainPassword) {
        if (props.isAdloginSkip()) {
            log.warn("PMIS adlogin skip enabled — skipping API_LoginCheck for userId={}", userId);
            return AdLoginResult.success();
        }
        if (!props.isAdloginUseRest()) {
            return AdLoginResult.pmisUnavailable(
                    "PMIS SOAP 验密未实现，请设置 agentic.pmis.adlogin-use-rest=true");
        }
        if (props.getWsPassword() == null || props.getWsPassword().isBlank()) {
            log.error("PMIS ws-password is empty — cannot obtain LBREST session");
            return AdLoginResult.pmisUnavailable(
                    "PMIS 服务账号未配置，请设置环境变量 PMIS_WS_PASSWORD 或 agentic.pmis.ws-password");
        }
        try {
            JsonNode ret = lbQuery("API_LoginCheck", Map.of(
                    "Puserid", userId,
                    "Ppassword", md5Hex(plainPassword)));
            return parseAdLoginOk(ret) ? AdLoginResult.success() : AdLoginResult.passwordWrong();
        } catch (Exception e) {
            log.warn("PMIS adLogin failed for userId={}: {}", userId, e.getMessage());
            return AdLoginResult.pmisUnavailable("PMIS 登录校验失败：" + e.getMessage());
        }
    }

    /**
     * 解析 API_LoginCheck 结果。
     * 成功时首列常为带千分位的 accountid（如 {@code 11,937}），不能用 {@code asInt} 判断。
     * 仅当首列字符串为 {@code -1} 时表示密码错误（对齐 ChatBI PmisRest.adLoginRest）。
     */
    static boolean parseAdLoginOk(JsonNode ret) {
        JsonNode records = ret.path("records");
        if (records.isArray() && !records.isEmpty()) {
            JsonNode row = records.get(0);
            JsonNode firstVal = row.isArray() ? row.get(0) : row.path("values").path(0);
            if (!firstVal.isMissingNode() && !firstVal.isNull()) {
                String codeText = firstVal.asText("").trim();
                if ("-1".equals(codeText)) {
                    return false;
                }
            }
        }
        int result = ret.path("result").asInt(-1);
        return result == 1;
    }

    public JsonNode lbQuery(String objectName, Map<String, String> params) throws Exception {
        if (!ensureRestSession()) {
            throw new IllegalStateException("LBREST session 获取失败");
        }
        return postQuery(objectName, params, true);
    }

    private JsonNode postQuery(String objectName, Map<String, String> params, boolean redoFlag) throws Exception {
        Map<String, Object> formObj = new LinkedHashMap<>();
        formObj.put("objectName", objectName);
        formObj.put("params", params);
        addQueryOption(formObj, 1, 10);

        String base = props.resolveLbrestBaseUrl();
        URI uri = URI.create(base + LB_URL_PREFIX + "/lbObject/query/");
        String body = "sessionId=" + urlEncode(liveBosSessionId)
                + "&requestData=" + urlEncode(JSON.writeValueAsString(formObj));

        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofMillis(Math.max(props.getAdloginTimeoutMs(), 5000)))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        JsonNode ret = JSON.readTree(response.body());
        String result = ret.path("result").asText("");
        if (redoFlag && CODE_SESSION_TIMEOUT.equals(result)) {
            liveBosSessionId = null;
            if (!ensureRestSession()) {
                throw new IllegalStateException("LBREST session 重新获取失败");
            }
            return postQuery(objectName, params, false);
        }
        return ret;
    }

    private boolean ensureRestSession() throws Exception {
        if (liveBosSessionId != null && !liveBosSessionId.isBlank()) {
            return true;
        }
        String base = props.resolveLbrestBaseUrl();
        String user = props.getWsUser();
        String password = props.getWsPassword();
        String query = "userId=" + urlEncode(user) + "&password=" + urlEncode(password);
        URI uri = URI.create(base + LB_URL_PREFIX + "/userService/login?" + query);

        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofMillis(Math.max(props.getAdloginTimeoutMs(), 5000)))
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        JsonNode ret = JSON.readTree(response.body());
        int result = ret.path("result").asInt(-9);
        String sessionId = ret.path("sessionId").asText(null);
        if (result > 0 && sessionId != null && !sessionId.isBlank()) {
            liveBosSessionId = sessionId;
            return true;
        }
        log.warn("PMIS REST login failed: result={}, message={}", result, ret.path("message").asText(""));
        return false;
    }

    private static void addQueryOption(Map<String, Object> requestData, int pageNo, int pageSize) {
        requestData.put("queryOption", Map.of(
                "batchNo", pageNo,
                "batchSize", pageSize,
                "queryCount", true,
                "valueOption", "DISPLAY"));
    }

    static String md5Hex(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("MD5 not available", e);
        }
    }

    private static String urlEncode(String value) {
        if (value == null) {
            return "";
        }
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
