package com.winning.ihs.agentrt.base.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.winning.ihs.agentrt.base.model.Result;

/**
 * 客户端远程日志路由 — 从 RootController 拆分。
 *
 * 挂载在 /agentrt，接收客户端日志并写入服务端。
 */
@RestController
@RequestMapping("/")
public class ClientLogController {
    /** 服务端统一日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(ClientLogController.class);

    /**
     * POST /log — 客户端远程写日志
     * 对齐 TS: LoggerFactory.getLogger(ClientLogController.class)
     */
    @PostMapping("/log")
    public Result<Boolean> writeLog(@RequestBody Map<String, Object> logEntry) {
        // 从日志条目中提取 service 字段，缺省为 "client"
        String service = logEntry.get("service") instanceof String ? (String) logEntry.get("service") : "client";
        // 从日志条目中提取 level 字段，缺省为 "info"
        String level = logEntry.get("level") instanceof String ? (String) logEntry.get("level") : "info";
        // 从日志条目中提取 message 字段，缺省为空串
        String message = logEntry.get("message") instanceof String ? (String) logEntry.get("message") : "";

        // 创建对应 service 的 Logger
        Logger logger = LoggerFactory.getLogger(ClientLogController.class);
        // 从日志条目中提取 extra 字段，缺省为空 Map
        @SuppressWarnings("unchecked")
        Map<String, Object> extra = logEntry.get("extra") instanceof Map ? (Map<String, Object>) logEntry.get("extra") : Map.of();

        // 按日志级别分发写入
        switch (level) {
            case "debug" -> logger.debug(message, extra);
            case "info"  -> logger.info(message, extra);
            case "warn"  -> logger.warn(message, extra);
            case "error" -> logger.error(message, extra);
            default      -> logger.info(message, extra);
        }

        return Result.success(true);
    }
}