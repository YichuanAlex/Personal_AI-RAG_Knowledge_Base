package com.winning.ihs.agentic.sync.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class GitDspaceRegisterUserRequest {

    @NotBlank
    private String userCode;

    /** 平台 numeric userId（写入 doppel/.avatar-health） */
    private String userId;
}
