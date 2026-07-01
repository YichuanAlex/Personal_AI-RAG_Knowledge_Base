package com.winning.ihs.agentic.modules.auth.util;

/** PMIS account_ad → 本系统 userCode（`.` 替换为字面量 `dot`）。 */
public final class UserCodeNormalizer {

    private UserCodeNormalizer() {}

    public static String fromAccountAd(String accountAd) {
        if (accountAd == null || accountAd.isBlank()) {
            return "";
        }
        return accountAd.trim().replace(".", "dot");
    }
}
