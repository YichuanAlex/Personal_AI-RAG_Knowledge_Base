package com.winning.ihs.agentic.sync.dto;

import lombok.Data;

/** git-dspace pull 请求 — scope: platform | user | all；user 时须带 userCode。 */
@Data
public class GitDspacePullRequest {
    /** platform = 仅 agents+system；user = 仅 doppel；all = 全部 */
    private String scope = "all";
    /** type=user/all 时必填 */
    private String userCode;
}
