package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.asset.group.GroupService;
import com.winning.ihs.agentrt.chat.group.GroupRouting;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 群组圆桌路由 — 列表、启动群组会话、状态查询。
 */
@RestController
@RequestMapping("/group")
public class GroupController {

    private final GroupService groupService;

    public GroupController(GroupService groupService) {
        this.groupService = groupService;
    }

    /** GET /group — 群组列表。 */
    @GetMapping
    public Result<List<Map<String, Object>>> list() {
        return Result.success(groupService.listGroups());
    }

    /** GET /group/{id} — 群组详情（含成员席位）。 */
    @GetMapping("/{id}")
    public Result<Map<String, Object>> detail(@PathVariable String id) {
        Map<String, Object> g = groupService.getGroup(id);
        if (g == null) return Result.error("Group not found: " + id);
        return Result.success(g);
    }

    /** POST /group/{id}/start — 启动群组会话并绑定。 */
    @PostMapping("/{id}/start")
    public Result<Map<String, Object>> start(@PathVariable String id,
                                             @RequestBody(required = false) Map<String, Object> body) {
        String sessionId = body != null && body.get("sessionId") instanceof String s ? s : null;
        Map<String, Object> started = groupService.start(id, sessionId);
        if (started == null) return Result.error("Group not found: " + id);
        return Result.success(started);
    }

    /** POST /group/stop — 解除会话群组绑定（切回单智能体）。 */
    @PostMapping("/stop")
    public Result<Map<String, Object>> stop(@RequestBody Map<String, Object> body) {
        String sessionId = body != null && body.get("sessionId") instanceof String s ? s : null;
        if (sessionId == null || sessionId.isBlank()) {
            return Result.error("sessionId is required");
        }
        return Result.success(groupService.stop(sessionId));
    }

    /** POST /group/{id}/interrupt — 用户喊停（最高优先级），立即进入收敛汇总。 */
    @PostMapping("/{id}/interrupt")
    public Result<Map<String, Object>> interrupt(@PathVariable String id,
                                                 @RequestBody Map<String, Object> body) {
        String sessionId = body != null && body.get("sessionId") instanceof String s ? s : null;
        if (sessionId == null || sessionId.isBlank()) {
            return Result.error("sessionId is required");
        }
        return Result.success(groupService.interrupt(sessionId));
    }

    /** GET /group/status?sessionId=xxx — 会话的群组状态。 */
    @GetMapping("/status")
    public Result<Map<String, Object>> status(@RequestParam String sessionId) {
        return Result.success(groupService.status(sessionId));
    }

    /** GET /group/user-queue?sessionId=xxx — 用户消息队列。 */
    @GetMapping("/user-queue")
    public Result<Map<String, Object>> userQueue(@RequestParam String sessionId) {
        return Result.success(groupService.userQueueStatus(sessionId));
    }

    /** POST /group/user-queue — 用户消息入队。 */
    @PostMapping("/user-queue")
    public Result<Map<String, Object>> enqueueUserQueue(@RequestBody Map<String, Object> body) {
        String sessionId = body != null && body.get("sessionId") instanceof String s ? s : null;
        String text = body != null && body.get("text") instanceof String t ? t : null;
        GroupRouting groupRouting = body != null
                ? GroupRouting.fromMap(body.get("groupRouting"))
                : GroupRouting.empty();
        if (sessionId == null || sessionId.isBlank()) {
            return Result.error("sessionId is required");
        }
        return Result.success(groupService.enqueueUserMessage(sessionId, text, groupRouting));
    }
}
