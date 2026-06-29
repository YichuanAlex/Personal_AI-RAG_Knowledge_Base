package com.winning.ihs.agentic.sync.dto;

import lombok.Data;

import java.util.List;

@Data
public class GitDspaceSyncAgentRequest {

    /** 智能体/分身 code（优先匹配 git_dspace 目录名） */
    private String code;

    /** 名称（code 匹配不到时回退） */
    private String name;

    /** 分身所属 userCode（sync-avatar 必填） */
    private String userCode;

    /** 平台 numeric userId（写入 doppel/.avatar-health，供 AgentRT 映射 userId→userCode） */
    private String userId;

    /** 关联资源（来自 8087 boundSkills/boundTools/boundMcp/boundA2ui） */
    private List<ItemRef> skills;
    private List<ItemRef> tools;
    private List<ItemRef> mcp;
    private List<ItemRef> a2ui;

    @Data
    public static class ItemRef {
        private String code;
    }
}
