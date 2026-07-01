package com.winning.ihs.agentic.modules.auth.pmis;

/**
 * PMIS 单用户原始档案（ygzh + ygxx 合并前）。
 */
public record PmisRawProfile(
        String userId,
        String accountAd,
        String accountId,
        String email,
        String status,
        String displayName,
        String phone,
        String deptId,
        String deptName
) {
}
