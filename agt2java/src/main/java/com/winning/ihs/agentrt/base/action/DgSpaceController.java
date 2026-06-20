package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.asset.dgspace.ContentKind;
import com.winning.ihs.agentrt.asset.dgspace.DgspaceService;
import com.winning.ihs.agentrt.asset.dgspace.DgspaceService;
import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 数字空间 catalog — 四仓概览、扫描摘要与重载。
 */
@RestController
@RequestMapping("/dgspace")
public class DgSpaceController {

    @GetMapping("/summary")
    public Result<Map<String, Object>> summary() {
        DgspaceService svc = resolveService();
        if (svc == null) {
            return Result.success(Map.of("enabled", false));
        }
        DgspaceService.ScanSummary s = svc.scanSummary();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("enabled", true);
        body.put("repoRoot", pathOf(svc.repoRoot()));
        body.put("systemRepo", pathOf(svc.contentRoot(ContentKind.SYSTEM)));
        body.put("agentsRepo", pathOf(svc.contentRoot(ContentKind.AGENTS)));
        body.put("doppelRepo", pathOf(svc.contentRoot(ContentKind.DOPPEL)));
        body.put("groupsRepo", pathOf(svc.contentRoot(ContentKind.GROUP)));
        body.put("agentDirCount", s.agentDirCount());
        body.put("agentRegisteredCount", s.agentRegisteredCount());
        body.put("groupDirCount", s.groupDirCount());
        body.put("groupRegisteredCount", s.groupRegisteredCount());
        body.put("doppelUserCount", s.doppelUserCount());
        body.put("systemSkills", s.systemSkills());
        body.put("systemCliTools", s.systemCliTools());
        body.put("systemMcps", s.systemMcps());
        body.put("systemA2ui", s.systemA2ui());
        body.put("systemRest", s.systemRest());
        body.put("systemJobs", s.systemJobs());
        return Result.success(body);
    }

    @GetMapping("/catalog")
    public Result<Map<String, Object>> catalog() {
        DgspaceService svc = resolveService();
        if (svc == null) {
            return Result.success(Map.of("enabled", false));
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("enabled", true);
        body.put("agentDirIds", svc.listAgentDirIds());
        body.put("groupDirIds", svc.listGroupDirIds());
        body.put("doppelUserIds", svc.listDoppelUserIds());
        body.put("agentNames", List.copyOf(svc.listAgents().keySet()));
        body.put("groupIds", svc.listGroups().stream().map(g -> g.getId()).toList());
        String userId = RequestCtx.currentUserId();
        if (userId != null && !userId.isBlank()) {
            body.put("avatars", svc.listAvatars(userId).stream().map(a -> a.getName()).toList());
        }
        return Result.success(body);
    }

    @PostMapping("/reload")
    public Result<Map<String, Object>> reload() {
        DgspaceService svc = resolveService();
        if (svc == null) {
            return Result.error("DgSpace not configured");
        }
        svc.reload();
        return Result.success(Map.of("reloaded", true));
    }

    private static DgspaceService resolveService() {
        DgspaceService svc = DgspaceService.current();
        return svc != null ? svc : DgspaceService.view(AgentRTProp.INSTANCE);
    }

    private static String pathOf(java.nio.file.Path path) {
        return path != null ? path.toString() : null;
    }
}
