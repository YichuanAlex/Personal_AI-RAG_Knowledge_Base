package com.winning.ihs.agentrt.base.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.interact.InteractRequest;
import com.winning.ihs.agentrt.core.interact.InteractService;
import com.winning.ihs.agentrt.base.model.Result;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 交互请求路由 — 对齐 TS interact segment。
 *
 * 提供人机交互请求的查询、回复和拒绝端点，
 * 用于处理需要人工审批的 Agent 操作（如权限确认、文件修改确认等）。
 */
@RestController
@RequestMapping({"/interact", "/interaction"})
public class InteractController {
    /** 服务端统一日志记录器 */
    private static final Logger log =
            LoggerFactory.getLogger(InteractController.class);

    /**
     * GET /interact — 查询待处理的交互请求
     * 若指定 sessionID 则返回该会话的请求列表，否则返回所有待处理请求。
     */
    @GetMapping
    public Result<List<InteractRequest>> list(@RequestParam(required = false) String sessionID) {
        if (sessionID != null && !sessionID.isEmpty()) {
            return Result.success(InteractService.INSTANCE.listBySession(sessionID));
        }
        return Result.success(InteractService.INSTANCE.listPending());
    }

    /**
     * POST /interact/{requestID}/reply — 回复指定交互请求（同意操作）
     */
    @PostMapping("/{requestID}/reply")
    public Result<Boolean> reply(@PathVariable String requestID,
                                  @RequestBody Map<String, Object> body) {
        Map<String, Object> data = body;
        Object nested = body.get("data");
        if (nested instanceof Map<?, ?> nestedMap) {
            @SuppressWarnings("unchecked")
            Map<String, Object> casted = (Map<String, Object>) nestedMap;
            data = casted;
        }
        boolean success = InteractService.INSTANCE.reply(requestID, data);
        return Result.success(success);
    }

    /**
     * POST /interact/{requestID}/reject — 拒绝指定交互请求
     */
    @PostMapping("/{requestID}/reject")
    public Result<Boolean> reject(@PathVariable String requestID) {
        boolean success = InteractService.INSTANCE.reject(requestID);
        return Result.success(success);
    }
}