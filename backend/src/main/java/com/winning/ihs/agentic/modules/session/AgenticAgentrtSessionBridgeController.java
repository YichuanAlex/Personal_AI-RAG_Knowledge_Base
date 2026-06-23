package com.winning.ihs.agentic.modules.session;

import com.winning.ihs.agentic.common.response.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/agentrt-bridge")
public class AgenticAgentrtSessionBridgeController {

    private final SessionService sessionService;

    public AgenticAgentrtSessionBridgeController(SessionService sessionService) {
        this.sessionService = sessionService;
    }

    @GetMapping("/session/{sessionId}")
    public ApiResponse<Map<String, Object>> sessionMeta(@PathVariable String sessionId) {
        return ApiResponse.ok(sessionService.bridgeSessionMeta(sessionId));
    }

    @GetMapping("/session/{sessionId}/message")
    public ApiResponse<List<Map<String, Object>>> messages(@PathVariable String sessionId) {
        return ApiResponse.ok(sessionService.bridgeMessages(sessionId));
    }

    @GetMapping("/session/{sessionId}/todo")
    public ApiResponse<List<Map<String, Object>>> todos(@PathVariable String sessionId) {
        return ApiResponse.ok(sessionService.bridgeTodos(sessionId));
    }

    @GetMapping("/session/status")
    public ApiResponse<List<Map<String, Object>>> sessionStatus() {
        return ApiResponse.ok(sessionService.bridgeSessionStatus());
    }
}
