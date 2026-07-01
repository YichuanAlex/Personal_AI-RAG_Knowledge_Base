package com.winning.ihs.agentic.modules.auth.dto;

public record AuthMeResponse(
        boolean loggedIn,
        boolean guest,
        AuthUserProfile profile
) {
}
