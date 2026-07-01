package com.winning.ihs.agentic.modules.auth.pmis;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PmisRestClientTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void parseAdLoginOk_acceptsSuccessWithFormattedAccountId() throws Exception {
        String body = """
                {"result":1,"records":[["11,937","李晓磊","登录成功！"]]}
                """;
        assertTrue(PmisRestClient.parseAdLoginOk(JSON.readTree(body)));
    }

    @Test
    void parseAdLoginOk_rejectsPasswordError() throws Exception {
        String body = """
                {"result":1,"records":[["-1",null,"用户密码错误！"]]}
                """;
        assertFalse(PmisRestClient.parseAdLoginOk(JSON.readTree(body)));
    }

    @Test
    void parseAdLoginOk_rejectsWhenResultNotOne() throws Exception {
        String body = """
                {"result":-9,"records":[]}
                """;
        assertFalse(PmisRestClient.parseAdLoginOk(JSON.readTree(body)));
    }
}
