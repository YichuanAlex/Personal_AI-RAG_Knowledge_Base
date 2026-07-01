package com.winning.ihs.agentic.modules.auth.service;

import com.winning.ihs.agentic.modules.auth.config.AuthProperties;
import com.winning.ihs.agentic.modules.auth.config.PmisProperties;
import com.winning.ihs.agentic.modules.auth.pmis.AdLoginResult;
import com.winning.ihs.agentic.modules.auth.pmis.PmisProfileClient;
import com.winning.ihs.agentic.modules.auth.pmis.PmisRawProfile;
import com.winning.ihs.agentic.modules.auth.pmis.PmisRestClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private PmisRestClient pmisRestClient;
    @Mock
    private PmisProfileClient pmisProfileClient;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        AuthProperties authProperties = new AuthProperties();
        PmisProperties pmisProperties = new PmisProperties();
        pmisProperties.setAdloginSkip(false);
        authService = new AuthService(authProperties, pmisProperties, pmisRestClient, pmisProfileClient);
    }

    @Test
    void loginSuccessBuildsProfile() {
        when(pmisRestClient.adLogin(eq("8432"), eq("pwd"))).thenReturn(AdLoginResult.success());
        when(pmisProfileClient.fetchByUserId("8432")).thenReturn(Optional.of(
                new PmisRawProfile("8432", "l.xl", "11937", "l.xl@winning.com.cn", "1",
                        "李晓磊", "18500312721", "6892", "研发部")));

        var profile = authService.login("8432", "pwd");

        assertEquals("8432", profile.userId());
        assertEquals("ldotxl", profile.userCode());
        assertEquals("李晓磊", profile.displayName());
        assertEquals("11937", profile.pmisId());
    }

    @Test
    void meReturnsGuestWhenNoCookieAndOptionalMode() {
        var me = authService.me(null);
        assertEquals(false, me.loggedIn());
        assertEquals(true, me.guest());
        assertEquals("admin", me.profile().userCode());
    }
}
