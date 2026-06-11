package com.winning.ihs.agentrt.base.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.base.service.SystemService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * System 路由 — 系统级全局控制。
 *
 * 端点:
 * - GET /system/status   — 业务级健康状态
 * - GET /system/config   — 全局配置读取
 * - PATCH /system/config — 全局配置更新
 * - POST /system/dispose — 实例销毁
 */
@RestController
@RequestMapping("/system")
public class SystemController {
    /** 系统级统一日志记录器 */
    private static final Logger log =
            LoggerFactory.getLogger(SystemController.class);

    /**
     * GET /system/status — 业务级健康状态，与 Root /health（进程存活）不同。
     */
    @GetMapping("/status")
    public Result<Map<String, Object>> status() {
        return Result.success(SystemService.INSTANCE.health());
    }

    /**
     * GET /system/config — 获取全局配置，对齐 TS global.config.get。
     * 返回包含更多全局级字段的配置（server, deployment 等）。
     */
    @GetMapping("/config")
    public Result<Map<String, Object>> getConfig() {
        return Result.success(SystemService.INSTANCE.getGlobalConfig());
    }

    /**
     * PATCH /system/config — 更新全局配置，对齐 TS global.config.update。
     * 有限更新：defaultAgent, defaultModel, smallModel, language。
     */
    @PatchMapping("/config")
    public Result<Map<String, Object>> updateConfig(@RequestBody Map<String, Object> config) {
        // 执行全局配置更新（仅支持安全属性）
        log.info("System config update: {}", config.keySet());
        SystemService.INSTANCE.updateGlobalConfig(config);
        return Result.success(SystemService.INSTANCE.getGlobalConfig());
    }

    /**
     * POST /system/dispose — 全局实例销毁，对齐 TS global.dispose。
     * 重置实例状态并广播销毁事件。
     */
    @PostMapping("/dispose")
    public Result<Boolean> dispose() {
        log.info("System dispose requested");
        return Result.success(SystemService.INSTANCE.disposeAll());
    }
}