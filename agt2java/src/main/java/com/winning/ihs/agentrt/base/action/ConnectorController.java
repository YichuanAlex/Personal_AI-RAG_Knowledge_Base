package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.group.EffectiveAgentResolver;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.core.connector.ConnectorService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 连接器列表 — 当前智能体/分身绑定的 MCP 与 REST 服务。
 */
@RestController
@RequestMapping("/connector")
public class ConnectorController {

    /**
     * GET /connector?agent=&sessionId= — 列出绑定连接器及会话启用状态
     */
    @GetMapping
    public Result<Map<String, Object>> listConnectors(
            @RequestParam String agent,
            @RequestParam(required = false) String sessionId) {
        if (agent == null || agent.isBlank()) {
            return Result.error(400, "agent is required");
        }
        if (sessionId != null && !sessionId.isBlank()) {
            RequestCtx.setCurrent(sessionId, RequestCtx.currentUserId(), RequestCtx.currentProviderId());
        }
        AgentInfo effective = EffectiveAgentResolver.resolveEffectiveAgent(sessionId, agent);
        if (effective == null) {
            return Result.error(400, "Agent '" + agent + "' not found");
        }
        return Result.success(ConnectorService.listForAgent(effective, sessionId));
    }
}
