package com.winning.ihs.agentic.controller;

import com.winning.ihs.agentrt.base.model.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.lang.management.ManagementFactory;
import java.util.Map;

/**
 * 健康检查 — 返回 agentic + agentrt runtime 状态。
 */
@RestController
@RequestMapping("/agentic/health")
public class AgenticHealthController {

    @GetMapping
    public Result<Map<String, Object>> health() {
        long uptimeMs = ManagementFactory.getRuntimeMXBean().getUptime();
        Map<String, Object> info = Map.of(
                "status", "UP",
                "service", "agentic",
                "uptime", uptimeMs
        );
        return Result.success(info);
    }
}
