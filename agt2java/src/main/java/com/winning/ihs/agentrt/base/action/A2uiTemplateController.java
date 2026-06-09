package com.winning.ihs.agentrt.base.action;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentResourceAllow;
import com.winning.ihs.agentrt.core.agt2ui.A2uiReasoningService;
import com.winning.ihs.agentrt.core.agt2ui.A2uiResourceIndex;
import com.winning.ihs.agentrt.core.bundle.BundleScopeService;
import com.winning.ihs.agentrt.core.bundle.ScopedBundle;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceRuntimeBinder;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceRuntimeContext;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceUserResolver;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;
import com.winning.ihs.agentrt.tools.a2ui.A2uiCatalogResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
    * A2UI 预设模板路由
 */
@RestController
@RequestMapping("/")
public class A2uiTemplateController {

    private static final Logger log = LoggerFactory.getLogger(A2uiTemplateController.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** formId 含 `.`（如 4.排班确认）时必须用 `{formId:.+}`，否则 Spring 可能只匹配到 `4` */
    @GetMapping("/a2ui-template/{formId:.+}")
    public ResponseEntity<Map<String, Object>> getTemplate(
            @PathVariable("formId") String formId,
            @RequestParam(required = false) String agent,
            @RequestParam(required = false) String bundleId) {
        String resolvedFormId = formId != null ? formId.trim() : "";
        String resolvedAgent = agent != null ? agent.trim() : "";
        log.debug("A2UI template request formId={}, agent={}, bundleId={}", resolvedFormId, resolvedAgent, bundleId);

        if (resolvedAgent.isEmpty()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorBody(
                    "agent query parameter is required"));
        }
        if (AgentService.INSTANCE == null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorBody("Agent service unavailable"));
        }
        AgentInfo agentInfo = AgentService.INSTANCE.getAgent(resolvedAgent);
        if (agentInfo == null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorBody(
                    "Agent '" + resolvedAgent + "' not found"));
        }

        RequestCtx.captureSessionDirectory();
        ScopedBundle lookupBundle = resolveLookupBundle(resolvedAgent);
        if (lookupBundle == null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorBody(
                    "Digital space bundle unavailable for agent '" + resolvedAgent + "'"));
        }

        A2uiResourceIndex.TemplateLookup found = null;
        A2uiCatalogResolver.TemplateHit hit = A2uiCatalogResolver.findTemplateInBundle(lookupBundle, resolvedFormId);
        if (hit != null && matchesBundleFilter(hit.bundleId, bundleId)) {
            found = new A2uiResourceIndex.TemplateLookup(
                    hit.filePath.toString(), hit.bundleId, null);
        }
        if (found == null) {
            log.warn("A2UI template not found: {}, agent={}, bundleId={}, a2uiDirs={}",
                    resolvedFormId, resolvedAgent, bundleId, lookupBundle.a2uiDirs());
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(errorBody(
                    "A2UI template '" + resolvedFormId + "' not found"));
        }

        if (AgentResourceAllow.actionForA2ui(agentInfo, resolvedFormId) == AgentResourceAllow.Action.DENY) {
            log.warn("a2ui template denied by agent policy: formId={}, agent={}", resolvedFormId, resolvedAgent);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(errorBody(
                    "A2UI template '" + resolvedFormId + "' denied for agent '" + resolvedAgent + "'"));
        }

        try {
            JsonNode content = A2uiCatalogResolver.loadTemplateContent(Path.of(found.filepath()));
            Object contentBody = MAPPER.convertValue(content, Object.class);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("formId", resolvedFormId);
            out.put("bundleId", found.bundleId());
            out.put("content", contentBody);
            return ResponseEntity.ok(out);
        } catch (Exception e) {
            log.error("Failed to load A2UI template {} from {}: {}",
                    resolvedFormId, found.filepath(), e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(errorBody(
                    "A2UI template '" + resolvedFormId + "' is corrupted"));
        }
    }

    @PostMapping("/a2ui-template/reasoning")
    public ResponseEntity<Map<String, Object>> reasoning(@RequestBody(required = false) Map<String, Object> body) {
        A2uiReasoningService.ReasoningRequest request = parseReasoningRequest(body);
        List<String> issues = A2uiReasoningService.validateRequest(request);
        if (!issues.isEmpty()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                    "values", Map.of(),
                    "errors", issues.stream().map(msg -> Map.of("message", msg)).toList()
            ));
        }

        log.info("a2ui reasoning request received: formId={}, sessionID={}, inputCount={}, reasoningCount={}",
                request.formId(),
                request.sessionID() != null ? request.sessionID() : "",
                request.inputParams().size(),
                request.inputParams().stream().filter(p -> "reasoning".equals(p.source())).count());

        A2uiReasoningService.ReasoningResult result = A2uiReasoningService.reason(request);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("values", result.values());
        response.put("errors", result.errors().stream()
                .map(err -> Map.of("name", err.name(), "message", err.message()))
                .toList());
        return ResponseEntity.ok(response);
    }

    /** HTTP 拉模板时按选中 agent 绑定数字空间 scope（system + 该 agent + 当前用户 doppel）。 */
    private static ScopedBundle resolveLookupBundle(String agent) {
        if (BundleScopeService.INSTANCE == null || agent == null || agent.isBlank()) {
            return null;
        }
        DgSpaceRuntimeBinder.bindForAgentName(agent);
        if (RequestCtx.currentDgSpaceRef() != null) {
            return BundleScopeService.INSTANCE.getCurrentBundle();
        }
        String agentDirId = resolveAgentDirId(agent);
        if (agentDirId == null) {
            return null;
        }
        return BundleScopeService.INSTANCE.getBundle(DgSpaceRuntimeContext.resolveBundleRefs(
                agentDirId, resolveRequestUserCode(), null));
    }

    private static String resolveAgentDirId(String agentName) {
        if (agentName == null || agentName.isBlank()) {
            return null;
        }
        if (AgentService.INSTANCE != null) {
            AgentInfo info = AgentService.INSTANCE.getAgent(agentName);
            if (info != null && info.getOptions() != null) {
                Object dirId = info.getOptions().get(MemoryWorkspaceScope.OPTION_DGSPACE_AGENT_ID);
                if (dirId instanceof String s && !s.isBlank()) {
                    return s.trim();
                }
            }
        }
        return agentName.trim();
    }

    private static String resolveRequestUserCode() {
        String userId = RequestCtx.currentUserId();
        if (userId == null || userId.isBlank()) {
            return null;
        }
        return DgSpaceUserResolver.resolveUserCode(userId);
    }

    private static boolean matchesBundleFilter(String actualBundleId, String bundleId) {
        if (bundleId == null || bundleId.isBlank()) {
            return true;
        }
        return bundleId.equals(actualBundleId)
                || (actualBundleId != null && actualBundleId.startsWith(bundleId + "/"));
    }

    private static A2uiReasoningService.ReasoningRequest parseReasoningRequest(Map<String, Object> body) {
        if (body == null) {
            return new A2uiReasoningService.ReasoningRequest(null, List.of(), null, null);
        }
        String formId = body.get("formId") instanceof String s ? s : null;
        String sessionID = body.get("sessionID") instanceof String s ? s : null;
        String sessionContext = body.get("sessionContext") instanceof String s ? s : null;
        List<A2uiReasoningService.InputParam> inputParams = new ArrayList<>();
        Object rawParams = body.get("inputParams");
        if (rawParams instanceof List<?> list) {
            for (Object item : list) {
                if (!(item instanceof Map<?, ?> map)) continue;
                inputParams.add(new A2uiReasoningService.InputParam(
                        map.get("source") instanceof String s ? s : null,
                        map.get("name") instanceof String s ? s : null,
                        map.get("dataType") instanceof String s ? s : null,
                        map.get("desc") instanceof String s ? s : null
                ));
            }
        }
        return new A2uiReasoningService.ReasoningRequest(formId, inputParams, sessionID, sessionContext);
    }

    private static Map<String, Object> errorBody(String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("data", null);
        body.put("errors", List.of(Map.of("message", message)));
        body.put("success", false);
        return body;
    }
}
