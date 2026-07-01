package com.winning.ihs.agentic.modules.auth.dto;

public record AuthUserProfile(
        String userId,
        String userCode,
        String username,
        String displayName,
        String phone,
        String email,
        String deptId,
        String deptName,
        String pmisId,
        String accountAd
) {
}
