package com.winning.ihs.agentrt.base.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.agtdto.ShareCreateRequest;
import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.base.model.Share;
import com.winning.ihs.agentrt.base.model.ShareSaved;
import com.winning.ihs.agentrt.base.service.ShareService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Share 路由 — 对齐 TS apihub segment: share。
 *
 * TS apihub 对应（9 个操作）:
 * - share.create       → POST /share                 ✅
 * - share save-by-code → POST /share/save-by-code     ✅
 * - share saved list   → GET  /share/saved             ✅
 * - share saved update → PATCH /share/saved/{savedID}  ✅
 * - share saved delete → DELETE /share/saved/{savedID} ✅
 * - share get          → GET  /share/{shareID}         ✅
 * - share data         → GET  /share/{shareID}/data    ✅
 * - share delete       → DELETE /share/{shareID}       ✅
 * - share sync         → POST /share/{shareID}/sync    ✅
 */
@RestController
@RequestMapping("/share")
public class ShareController {
    /** 服务端统一日志记录器 */
    private static final Logger log =
            LoggerFactory.getLogger(ShareController.class);

    // ===== POST /share — 创建分享 =====

    /**
     * POST /share — 创建分享链接，对齐 TS share.create。
     */
    @PostMapping
    public Result<Map<String, Object>> createShare(@RequestBody ShareCreateRequest request) {
        log.info("Create share for session: {}", request.getSessionID());
        try {
            Share share = ShareService.INSTANCE.create(
                    request.getSessionID(),
                    request.getUser_id(),
                    request.getMessage_id(),
                    request.getAllow_continue_ask());
            return Result.success(Map.of(
                    "id", share.getId(),
                    "shareCode", share.getShareCode(),
                    "secret", share.getSecret(),
                    "sessionId", share.getSessionId(),
                    "allowContinueAsk", share.getAllowContinueAsk()
            ));
        } catch (Exception e) {
            log.warn("Create share failed: {}", e.getMessage());
            return Result.error("Share creation failed: " + e.getMessage());
        }
    }

    // ===== POST /share/save-by-code — 通过 code 保存 =====

    /**
     * POST /share/save-by-code — 通过分享码保存分享到个人列表，对齐 TS share.saveByCode。
     */
    @PostMapping("/save-by-code")
    public Result<Map<String, Object>> saveByCode(@RequestBody Map<String, String> body) {
        String code = body.get("code");
        String title = body.get("title");
        String userId = body.getOrDefault("user_id", "usr_default");
        log.info("Save by code: code={}", code);

        try {
            ShareSaved saved = ShareService.INSTANCE.saveByCode(code, userId, title);
            return Result.success(Map.of("id", saved.getId(), "shareId", saved.getShareId()));
        } catch (IllegalArgumentException e) {
            return Result.error(400, e.getMessage());
        } catch (Exception e) {
            log.warn("Save by code failed: {}", e.getMessage());
            return Result.error("Save by code failed: " + e.getMessage());
        }
    }

    // ===== GET /share/saved — 列出已保存分享 =====

    /**
     * GET /share/saved — 列出用户已保存的分享列表，对齐 TS share.saved list。
     */
    @GetMapping("/saved")
    public Result<List<ShareSaved>> listSaved(@RequestParam(required = false) String userId) {
        return Result.success(ShareService.INSTANCE.listSaved(userId));
    }

    // ===== PATCH /share/saved/{savedID} — 更新 saved 标题 =====

    /**
     * PATCH /share/saved/{savedID} — 更新已保存分享的标题，对齐 TS share.saved update。
     */
    @PatchMapping("/saved/{savedID}")
    public Result<Void> updateSavedTitle(@PathVariable String savedID,
                                          @RequestBody Map<String, String> body) {
        String title = body.get("title");
        ShareService.INSTANCE.updateSavedTitle(savedID, title);
        return Result.success();
    }

    // ===== DELETE /share/saved/{savedID} — 删除 saved =====

    /**
     * DELETE /share/saved/{savedID} — 删除已保存分享，对齐 TS share.saved delete。
     */
    @DeleteMapping("/saved/{savedID}")
    public Result<Void> deleteSaved(@PathVariable String savedID) {
        ShareService.INSTANCE.deleteSaved(savedID);
        return Result.success();
    }

    // ===== GET /share/{shareID} — 获取分享详情 =====

    /**
     * GET /share/{shareID} — 获取分享详情，对齐 TS share.get。
     */
    @GetMapping("/{shareID}")
    public Result<Share> getShare(@PathVariable String shareID) {
        Share share = ShareService.INSTANCE.getShare(shareID);
        if (share == null) {
            return Result.error(404, "Share not found: " + shareID);
        }
        return Result.success(share);
    }

    // ===== GET /share/{shareID}/data — 获取分享数据 =====

    /**
     * GET /share/{shareID}/data — 获取分享的完整数据内容，对齐 TS share.data。
     */
    @GetMapping("/{shareID}/data")
    public Result<List<Map<String, Object>>> getShareData(
            @PathVariable String shareID,
            @RequestParam(required = false) String userMessageID) {
        try {
            return Result.success(ShareService.INSTANCE.getShareData(shareID, userMessageID));
        } catch (IllegalArgumentException e) {
            return Result.error(404, e.getMessage());
        } catch (Exception e) {
            log.warn("Get share data failed: {}", e.getMessage());
            return Result.error("Share data fetch failed: " + e.getMessage());
        }
    }

    // ===== DELETE /share/{shareID} — 删除分享（需 secret 验证） =====

    /**
     * DELETE /share/{shareID} — 删除分享（需提供 secret 验证），对齐 TS share.delete。
     */
    @DeleteMapping("/{shareID}")
    public Result<Void> deleteShare(@PathVariable String shareID,
                                     @RequestBody Map<String, String> body) {
        String secret = body.get("secret");
        try {
            boolean ok = ShareService.INSTANCE.deleteShare(shareID, secret);
            if (ok) return Result.success();
            return Result.error(404, "Share not found: " + shareID);
        } catch (IllegalArgumentException e) {
            return Result.error(400, e.getMessage());
        }
    }

    // ===== POST /share/{shareID}/sync — 同步分享 =====

    /**
     * POST /share/{shareID}/sync — 同步分享数据到最新状态，对齐 TS share.sync。
     */
    @PostMapping("/{shareID}/sync")
    public Result<Map<String, Object>> syncShare(@PathVariable String shareID,
                                                   @RequestBody Map<String, Object> body) {
        String secret = (String) body.get("secret");
        try {
            return Result.success(ShareService.INSTANCE.syncShare(shareID, secret));
        } catch (IllegalArgumentException e) {
            return Result.error(400, e.getMessage());
        }
    }
}