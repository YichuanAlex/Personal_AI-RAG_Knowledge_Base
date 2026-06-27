package com.winning.ihs.agentic.sync.dto;

import java.util.List;

public record GitDspaceSyncAgentView(
        boolean synced,
        String localPath,
        String matchedBy,
        List<String> resourcesCopied,
        boolean reloaded
) {
}
