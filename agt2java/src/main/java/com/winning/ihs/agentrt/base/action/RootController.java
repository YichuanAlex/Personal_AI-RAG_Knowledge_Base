package com.winning.ihs.agentrt.base.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.base.service.SystemService;

/**
 * Root HTTP 路由 — health / version / ping / command 列表。
 */
@RestController
@RequestMapping("/")
public class RootController {
    private static final Logger log = LoggerFactory.getLogger(RootController.class);

    // ── 健康检查 & 元信息 ──

    @GetMapping("/health")
    public Result<Map<String, Object>> health() {
        long uptimeMs = ManagementFactory.getRuntimeMXBean().getUptime();
        Map<String, Object> info = Map.of(
                "status", "UP",
                "version", "0.1.0-SNAPSHOT",
                "uptime", uptimeMs
        );
        return Result.success(info);
    }

    @GetMapping("/version")
    public Result<Map<String, String>> version() {
        Map<String, String> info = Map.of(
                "version", "0.1.0-SNAPSHOT",
                "name", "agentrt"
        );
        return Result.success(info);
    }

    @GetMapping("/ping")
    public Result<String> ping() {
        return Result.success("pong");
    }

    /**
     * GET /event — SSE 事件流，对齐 /system/event 的别名，兼容前端 /agentrt/event 代理路径。
     */
    @GetMapping("/event")
    public SseEmitter eventStream() {
        return SystemService.INSTANCE.createEventEmitter();
    }

    // ── 预设命令列表 ──

    /**
     * GET /command — 获取所有可用命令列表
     * 对齐 TS: Preset.list() → Preset.Info[]
     */
    @GetMapping("/command")
    public Result<List<Map<String, Object>>> listCommands() {
        List<Map<String, Object>> commands = new ArrayList<>();
        String[] defaultCommands = {"message", "prompt_async", "command", "shell"};
        for (String cmd : defaultCommands) {
            Map<String, Object> preset = new LinkedHashMap<>();
            preset.put("name", cmd);
            preset.put("description", "Default preset: " + cmd);
            commands.add(preset);
        }
        return Result.success(commands);
    }
}