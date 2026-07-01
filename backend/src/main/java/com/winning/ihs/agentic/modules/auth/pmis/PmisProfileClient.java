package com.winning.ihs.agentic.modules.auth.pmis;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;

/** 按工号从 PMIS 查询账户与员工信息。 */
@Component
public class PmisProfileClient {

    private static final Logger log = LoggerFactory.getLogger(PmisProfileClient.class);

    private final PmisRestClient restClient;

    public PmisProfileClient(PmisRestClient restClient) {
        this.restClient = restClient;
    }

    public Optional<PmisRawProfile> fetchByUserId(String userId) {
        if (userId == null || userId.isBlank()) {
            return Optional.empty();
        }
        try {
            JsonNode accountResult = restClient.lbQuery("API_Search_ygzh", Map.of(
                    "Pcxlx", "1",
                    "Pgh", userId.trim()));
            Map<String, String> account = PmisRecordParser.firstRow(accountResult);
            if (account.isEmpty()) {
                log.warn("PMIS account not found for userId={}", userId);
                return Optional.empty();
            }

            JsonNode staffResult = restClient.lbQuery("API_Search_ygxx", Map.of(
                    "Pcxlx", "1",
                    "Pgh", userId.trim()));
            Map<String, String> staff = PmisRecordParser.firstRow(staffResult);

            String resolvedUserId = firstNonBlank(account.get("userid"), userId.trim());
            return Optional.of(new PmisRawProfile(
                    resolvedUserId,
                    account.getOrDefault("account_ad", ""),
                    account.getOrDefault("accountid", ""),
                    firstNonBlank(account.get("email"), staff.get("email")),
                    account.getOrDefault("status", ""),
                    firstNonBlank(staff.get("username"), account.get("username")),
                    staff.getOrDefault("tel", ""),
                    firstNonBlank(staff.get("deptid"), account.get("deptid")),
                    firstNonBlank(staff.get("deptname"), account.get("deptname"))));
        } catch (Exception e) {
            log.warn("PMIS profile fetch failed for userId={}: {}", userId, e.getMessage());
            return Optional.empty();
        }
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return "";
    }
}
