package com.winning.ihs.agentrt.tools.srch;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;

import java.util.List;

/** 单族工具搜索 — 供 ToolSearchService 编排 */
public interface ToolFamilySearcher {

    ToolFamily family();

    boolean isAvailable(AgentInfo agent);

    List<ToolSearchHit> search(String query, String scope, int topK, AgentInfo agent);
}
