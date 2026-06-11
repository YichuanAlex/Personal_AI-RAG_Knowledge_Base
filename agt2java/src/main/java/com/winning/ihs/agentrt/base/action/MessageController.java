package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.core.interact.ResumeWorker;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessagePart;


/**
 * Message API controller — mirrors TS SessionMessageRoutes 1:1.
 *
 * Uses MessageService for DB-backed persistence instead of PromptService memory store.
 * API reads go to DB for consistency; streaming writes go through MessageService cache.
 */
@RestController
@RequestMapping("/session/{sessionID}/message")
public class MessageController {
    /**
     * GET /session/{sessionID}/message — 列出会话的所有消息
     * 支持 start 和 limit 参数进行分页。
     */
    @GetMapping
    public Result<List<ChatMessage>> listMessages(@PathVariable String sessionID,
                                                  @RequestParam(required = false) Integer start,
                                                  @RequestParam(required = false) Integer limit) {
        List<ChatMessage> msgs = MessageService.INSTANCE.getMessagesFromDb(sessionID);
        repairAwaitSurfaceOutputs(sessionID, msgs);
        int s = start != null ? start : 0;
        int l = limit != null ? Math.min(limit, msgs.size() - s) : msgs.size() - s;
        if (s >= msgs.size()) return Result.success(List.of());
        return Result.success(msgs.subList(s, s + l));
    }

    /**
     * GET /session/{sessionID}/message/{messageID} — 获取指定消息详情
     */
    @GetMapping("/{messageID}")
    public Result<ChatMessage> getMessage(@PathVariable String sessionID,
                                          @PathVariable String messageID) {
        ChatMessage msg = MessageService.INSTANCE.getMessageById(sessionID, messageID);
        if (msg == null) {
            return Result.error(404, "Message not found");
        }
        repairAwaitSurfaceOutput(sessionID, msg);
        return Result.success(msg);
    }

    /**
     * DELETE /session/{sessionID}/message/{messageID}/part/{partID} — 删除消息的指定 Part
     */
    @DeleteMapping("/{messageID}/part/{partID}")
    public Result<Void> deletePart(@PathVariable String sessionID,
                                   @PathVariable String messageID,
                                   @PathVariable String partID) {
        MessageService.INSTANCE.deletePart(partID, sessionID, messageID);
        return Result.success();
    }

    /**
     * PATCH /session/{sessionID}/message/{messageID}/part/{partID} — 更新消息的指定 Part 文本内容
     */
    @PatchMapping("/{messageID}/part/{partID}")
    public Result<Void> updatePart(@PathVariable String sessionID,
                                   @PathVariable String messageID,
                                   @PathVariable String partID,
                                   @RequestBody Map<String, Object> body) {
        // 在缓存中查找目标消息和 Part 并更新其文本
        List<ChatMessage> msgs = MessageService.INSTANCE.getMessages(sessionID);
        for (ChatMessage msg : msgs) {
            if (msg.getInfo().getId().equals(messageID)) {
                for (MessagePart part : msg.getParts()) {
                    if (part.getId().equals(partID)) {
                        if (body.containsKey("text")) part.setText((String) body.get("text"));
                        MessageService.INSTANCE.updatePart(part);
                        return Result.success();
                    }
                }
            }
        }
        return Result.error(404, "Message or part not found");
    }

    private void repairAwaitSurfaceOutputs(String sessionID, List<ChatMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            return;
        }
        for (ChatMessage message : messages) {
            repairAwaitSurfaceOutput(sessionID, message);
        }
    }

    private void repairAwaitSurfaceOutput(String sessionID, ChatMessage message) {
        if (message == null || message.getParts() == null || message.getParts().isEmpty()) {
            return;
        }
        for (MessagePart part : message.getParts()) {
            ResumeWorker.tryRepairCompletedAwaitSurfacePart(part, sessionID);
        }
    }
}