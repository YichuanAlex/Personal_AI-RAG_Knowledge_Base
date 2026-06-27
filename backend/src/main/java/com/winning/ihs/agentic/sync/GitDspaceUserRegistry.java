package com.winning.ihs.agentic.sync;

import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** 记录前端注册过的 userCode，供 user 仓定时 pull。 */
@Component
public class GitDspaceUserRegistry {

    private final Set<String> registered = ConcurrentHashMap.newKeySet();

    /**
     * 注册 userCode。
     *
     * @return 是否为首次注册（首次需立即 sync user 仓）
     */
    public boolean register(String userCode) {
        if (userCode == null || userCode.isBlank()) {
            return false;
        }
        return registered.add(userCode.trim());
    }

    public Set<String> registeredUserCodes() {
        return Set.copyOf(registered);
    }
}
