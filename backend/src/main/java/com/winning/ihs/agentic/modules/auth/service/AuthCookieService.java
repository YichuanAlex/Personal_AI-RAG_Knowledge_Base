package com.winning.ihs.agentic.modules.auth.service;

import com.winning.ihs.agentic.modules.auth.config.AuthProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;

@Service
public class AuthCookieService {

    private final AuthProperties authProperties;

    public AuthCookieService(AuthProperties authProperties) {
        this.authProperties = authProperties;
    }

    public String cookieName() {
        return authProperties.getCookie().getName();
    }

    public void write(HttpServletResponse response, String userId) {
        ResponseCookie cookie = ResponseCookie.from(cookieName(), userId)
                .httpOnly(true)
                .path("/")
                .maxAge(authProperties.getCookie().getMaxAgeSeconds())
                .sameSite("Lax")
                .build();
        response.addHeader("Set-Cookie", cookie.toString());
    }

    public void clear(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from(cookieName(), "")
                .httpOnly(true)
                .path("/")
                .maxAge(0)
                .sameSite("Lax")
                .build();
        response.addHeader("Set-Cookie", cookie.toString());
    }

    public String read(jakarta.servlet.http.HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        String name = cookieName();
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) {
                String value = cookie.getValue();
                return value != null && !value.isBlank() ? value.trim() : null;
            }
        }
        return null;
    }
}
