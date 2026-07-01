package com.winning.ihs.agentic.modules.auth.service;

import com.winning.ihs.agentic.common.exception.AppException;
import com.winning.ihs.agentic.modules.auth.config.AuthProperties;
import com.winning.ihs.agentic.modules.auth.config.PmisProperties;
import com.winning.ihs.agentic.modules.auth.dto.AuthMeResponse;
import com.winning.ihs.agentic.modules.auth.dto.AuthUserProfile;
import com.winning.ihs.agentic.modules.auth.pmis.AdLoginResult;
import com.winning.ihs.agentic.modules.auth.pmis.PmisProfileClient;
import com.winning.ihs.agentic.modules.auth.pmis.PmisRawProfile;
import com.winning.ihs.agentic.modules.auth.pmis.PmisRestClient;
import com.winning.ihs.agentic.modules.auth.util.UserCodeNormalizer;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class AuthService {

    private static final long PROFILE_CACHE_TTL_MS = 5 * 60_000L;

    private final AuthProperties authProperties;
    private final PmisProperties pmisProperties;
    private final PmisRestClient pmisRestClient;
    private final PmisProfileClient pmisProfileClient;
    private final Map<String, CacheEntry> profileCache = new ConcurrentHashMap<>();

    public AuthService(
            AuthProperties authProperties,
            PmisProperties pmisProperties,
            PmisRestClient pmisRestClient,
            PmisProfileClient pmisProfileClient) {
        this.authProperties = authProperties;
        this.pmisProperties = pmisProperties;
        this.pmisRestClient = pmisRestClient;
        this.pmisProfileClient = pmisProfileClient;
    }

    public AuthUserProfile login(String username, String password) {
        String userId = username.trim();
        if (userId.isEmpty()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "工号不能为空");
        }

        if (!pmisProperties.isAdloginSkip()) {
            AdLoginResult loginResult = pmisRestClient.adLogin(userId, password);
            if (!loginResult.ok()) {
                if (loginResult.passwordMismatch()) {
                    throw new AppException(HttpStatus.UNAUTHORIZED, loginResult.errorMessage());
                }
                throw new AppException(HttpStatus.SERVICE_UNAVAILABLE, loginResult.errorMessage());
            }
        }

        PmisRawProfile raw = pmisProfileClient.fetchByUserId(userId)
                .orElseThrow(() -> new AppException(HttpStatus.UNAUTHORIZED, "PMIS 用户档案不存在"));
        if (!"1".equals(raw.status())) {
            throw new AppException(HttpStatus.FORBIDDEN, "账号已停用");
        }

        String userCode = UserCodeNormalizer.fromAccountAd(raw.accountAd());
        if (userCode.isBlank()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "PMIS account_ad 为空，无法生成 userCode");
        }

        AuthUserProfile profile = toProfile(raw, userCode);
        profileCache.put(userId, new CacheEntry(profile, System.currentTimeMillis()));
        return profile;
    }

    public AuthMeResponse me(String cookieUserId) {
        if (cookieUserId != null && !cookieUserId.isBlank()) {
            AuthUserProfile profile = resolveLoggedInProfile(cookieUserId.trim());
            return new AuthMeResponse(true, false, profile);
        }
        if (authProperties.isOptional()) {
            return new AuthMeResponse(false, true, guestProfile());
        }
        return new AuthMeResponse(false, false, guestProfile());
    }

    public void logout(String userId) {
        if (userId != null && !userId.isBlank()) {
            profileCache.remove(userId.trim());
        }
    }

    private AuthUserProfile resolveLoggedInProfile(String userId) {
        CacheEntry cached = profileCache.get(userId);
        if (cached != null && !cached.isExpired()) {
            return cached.profile();
        }
        PmisRawProfile raw = pmisProfileClient.fetchByUserId(userId)
                .orElseThrow(() -> new AppException(HttpStatus.UNAUTHORIZED, "登录态无效，请重新登录"));
        String userCode = UserCodeNormalizer.fromAccountAd(raw.accountAd());
        if (userCode.isBlank()) {
            throw new AppException(HttpStatus.UNAUTHORIZED, "登录态无效，请重新登录");
        }
        AuthUserProfile profile = toProfile(raw, userCode);
        profileCache.put(userId, new CacheEntry(profile, System.currentTimeMillis()));
        return profile;
    }

    private AuthUserProfile guestProfile() {
        AuthProperties.Guest guest = authProperties.getGuest();
        return new AuthUserProfile(
                guest.getUserId(),
                guest.getUserCode(),
                guest.getUserCode(),
                guest.getDisplayName(),
                "",
                "",
                "",
                "",
                "",
                "");
    }

    private static AuthUserProfile toProfile(PmisRawProfile raw, String userCode) {
        return new AuthUserProfile(
                raw.userId(),
                userCode,
                raw.userId(),
                raw.displayName(),
                raw.phone(),
                raw.email(),
                raw.deptId(),
                raw.deptName(),
                raw.accountId(),
                raw.accountAd());
    }

    private record CacheEntry(AuthUserProfile profile, long cachedAtMs) {
        boolean isExpired() {
            return System.currentTimeMillis() - cachedAtMs > PROFILE_CACHE_TTL_MS;
        }
    }
}
