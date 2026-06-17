package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.RestAuthConfig;
import com.winning.ihs.agentrt.core.config.RestConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.Socket;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * RestAuth confusion_login 集成测试 — 依赖 winex-base SSH 隧道（127.0.0.1:8094 → 172.16.7.105:80）。
 * 凭证与 application.yml rest.auth 段一致；网络不可达时自动跳过。
 */
@Disabled("REST集成测试，依赖内网SSH隧道")
class RestAuthProviderLoginIT {

    /** winex-base 隧道本地端口 */
    private static final String TUNNEL_LOGIN_URL = "http://127.0.0.1:8094";
    private static final int TUNNEL_PORT = 8094;

    private String savedLoginUrl;
    private String savedToken;
    private Boolean savedAutoLogin;

    @BeforeEach
    void setUpAuthConfig() {
        RestAuthConfig auth = auth();
        savedLoginUrl = auth.getLoginUrl();
        savedToken = auth.getToken();
        savedAutoLogin = auth.isAutoLogin();

        // 无 Spring 上下文时 AgentRTProp.INSTANCE 只读环境变量，需手动注入 REST auth 配置
        RestConfig rest = AgentRTProp.INSTANCE.getRest();
        rest.setEnabled(true);
        auth.setEnabled(true);
        auth.setAutoLogin(true);
        auth.setLoginUrl(TUNNEL_LOGIN_URL);
        auth.setUsername("cs004");
        auth.setPassword("1");
        auth.setPlaintextCredentials(true);
        auth.setCurrentOrgId("993798");
        auth.setOrgName("湖滨测试");
        auth.setHospitalSoid("991827");
        auth.setLoginTimeoutMs(15_000);
        auth.setToken("");
    }

    @AfterEach
    void restoreAuthConfig() {
        RestAuthConfig auth = auth();
        if (savedLoginUrl != null) auth.setLoginUrl(savedLoginUrl);
        if (savedToken != null) auth.setToken(savedToken);
        if (savedAutoLogin != null) auth.setAutoLogin(savedAutoLogin);
    }

    @Test
    void confusionLoginViaTunnelReturnsBearerToken() {
        Assumptions.assumeTrue(isReachable("127.0.0.1", TUNNEL_PORT),
                "winex-base tunnel not reachable on :" + TUNNEL_PORT);

        RestAuthConfig auth = auth();
        assertThat(auth.isEnabled()).isTrue();
        assertThat(auth.hasLoginCredentials()).isTrue();

        RestAuthProvider provider = new RestAuthProvider();
        provider.refresh(true);

        assertThat(provider.hasBearerToken()).isTrue();
        String authorization = provider.authorizationHeader();
        assertThat(authorization).startsWith("Bearer ");
        assertThat(authorization.length()).isGreaterThan("Bearer ".length() + 20);
    }

    @Test
    void authConfigMatchesApplicationYaml() {
        RestAuthConfig auth = auth();
        assertThat(auth.isEnabled()).isTrue();
        assertThat(auth.isAutoLogin()).isTrue();
        // local profile 将 loginUrl 覆盖为 winex-base 隧道
        assertThat(auth.getLoginUrl()).isEqualTo("http://127.0.0.1:8094");
        assertThat(auth.getUsername()).isEqualTo("cs004");
        assertThat(auth.getPassword()).isEqualTo("1");
        assertThat(auth.isPlaintextCredentials()).isTrue();
        assertThat(auth.getCurrentOrgId()).isEqualTo("993798");
        assertThat(auth.getOrgName()).isEqualTo("湖滨测试");
        assertThat(auth.getHospitalSoid()).isEqualTo("991827");
        assertThat(auth.getLoginTimeoutMs()).isEqualTo(15_000);
    }

    private static RestAuthConfig auth() {
        return AgentRTProp.INSTANCE.getRest().getAuth();
    }

    private static boolean isReachable(String host, int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 3000);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
