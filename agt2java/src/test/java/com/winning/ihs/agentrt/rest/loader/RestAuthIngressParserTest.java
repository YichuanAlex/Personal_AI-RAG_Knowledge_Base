package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.RestAuthConfig;
import com.winning.ihs.agentrt.core.config.RestAuthIngressConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class RestAuthIngressParserTest {

    private RestAuthIngressConfig previousIngress;

    @BeforeEach
    void enableBoth() {
        RestAuthConfig auth = AgentRTProp.INSTANCE.getRest().getAuth();
        previousIngress = auth.getIngress();
        RestAuthIngressConfig ingress = new RestAuthIngressConfig();
        ingress.setMode("both");
        ingress.setAuthorizationHeader(true);
        auth.setIngress(ingress);
    }

    @AfterEach
    void restore() {
        AgentRTProp.INSTANCE.getRest().getAuth().setIngress(previousIngress);
    }

    @Test
    void parseAuthorizationHeader() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("Authorization", "Bearer header-token");
        req.addHeader("X-Winex-User-Code", "cs004");
        req.addHeader("X-Winex-Current-Org-Id", "993798");

        RestAuthIngressPayload payload = RestAuthIngressParser.parse(req);

        assertThat(payload.hasToken()).isTrue();
        assertThat(payload.bearerToken()).isEqualTo("Bearer header-token");
        assertThat(payload.userCode()).isEqualTo("cs004");
        assertThat(payload.currentOrgId()).isEqualTo("993798");
    }

    @Test
    void parseCookieWhenHeaderMissing() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setCookies(new jakarta.servlet.http.Cookie("access_token", "cookie-token-value"));

        RestAuthIngressPayload payload = RestAuthIngressParser.parse(req);

        assertThat(payload.hasToken()).isTrue();
        assertThat(payload.bearerToken()).isEqualTo("Bearer cookie-token-value");
    }

    @Test
    void returnsEmptyWhenIngressOff() {
        AgentRTProp.INSTANCE.getRest().getAuth().getIngress().setMode("off");
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("Authorization", "Bearer x");

        assertThat(RestAuthIngressParser.parse(req).hasToken()).isFalse();
    }
}
