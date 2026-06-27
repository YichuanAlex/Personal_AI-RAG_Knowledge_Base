package com.winning.ihs.agentic.sync.dto;

public record GitDspaceRegisterUserView(
        String userCode,
        boolean firstRegister,
        boolean syncTriggered
) {
}
