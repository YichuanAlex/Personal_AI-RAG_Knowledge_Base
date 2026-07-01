package com.winning.ihs.agentic.modules.auth.controller;

import com.winning.ihs.agentic.common.response.ApiResponse;
import com.winning.ihs.agentic.modules.auth.dto.AuthLoginRequest;
import com.winning.ihs.agentic.modules.auth.dto.AuthMeResponse;
import com.winning.ihs.agentic.modules.auth.dto.AuthUserProfile;
import com.winning.ihs.agentic.modules.auth.service.AuthCookieService;
import com.winning.ihs.agentic.modules.auth.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AgenticAuthController {

    private final AuthService authService;
    private final AuthCookieService authCookieService;

    public AgenticAuthController(AuthService authService, AuthCookieService authCookieService) {
        this.authService = authService;
        this.authCookieService = authCookieService;
    }

    @PostMapping("/login")
    public ApiResponse<AuthUserProfile> login(
            @Valid @RequestBody AuthLoginRequest request,
            HttpServletResponse response) {
        AuthUserProfile profile = authService.login(request.username(), request.password());
        authCookieService.write(response, profile.userId());
        return ApiResponse.ok(profile);
    }

    @GetMapping("/me")
    public ApiResponse<AuthMeResponse> me(HttpServletRequest request) {
        String userId = authCookieService.read(request);
        return ApiResponse.ok(authService.me(userId));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        String userId = authCookieService.read(request);
        authService.logout(userId);
        authCookieService.clear(response);
        return ApiResponse.ok(null);
    }
}
