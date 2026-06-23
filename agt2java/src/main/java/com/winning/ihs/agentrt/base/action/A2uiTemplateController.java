package com.winning.ihs.agentrt.base.action;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentResourceAllow;
import com.winning.ihs.agentrt.core.bundle.BundleScopeService;
import com.winning.ihs.agentrt.core.bundle.ScopedBundle;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.asset.group.EffectiveAgentResolver;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.avatar.Avatar;
import com.winning.ihs.agentrt.asset.policy.AgentResourceAllow;
import com.winning.ihs.agentrt.asset.bundle.RuntimeAssetsLoader;
import com.winning.ihs.agentrt.asset.bundle.BundleAssets;
import com.winning.ihs.agentrt.asset.policy.AgentResourceAllow;
import com.winning.ihs.agentrt.core.agt2ui.A2uiReasoningService;
import com.winning.ihs.agentrt.core.agt2ui.A2uiResourceIndex;
import com.winning.ihs.agentrt.core.agt2ui.A2uiResourceService;
import com.winning.ihs.agentrt.tools.a2ui.A2uiCatalogResolver;
import com.winning.ihs.agentrt.tools.a2ui.A2uiFormIdResolver;
import com.winning.ihs.agentrt.tools.a2ui.A2uiTemplateJsonMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A2UI 预设模板路由（对齐 TS /a2ui-template）。
 */
@RestController
@RequestMapping("/")
public class A2uiTemplateController {

    private static final Logger log = LoggerFactory.getLogger(A2uiTemplateController.class);

    /** formId 含 `.`（如 4.排班确认）时必须用 `{formId:.+}`，否则 Spring 可能只匹配到 `4` */
    @GetMapping(value = "/a2ui-template/{formId:.+}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> getTemplate(
            @PathVariable("formId") String formId,
            @RequestParam(required = false) String agent,
            @RequestParam(required = false) String surfaceId,
            @RequestParam(required = false) String bundleId) {
        String resolvedFormId = formId != null ? formId.trim() : "";
        log.debug("A2UI template request formId={}, surfaceId={}, agent={}, bundleId={}",
                resolvedFormId, surfaceId, agent, bundleId);

        AgentInfo agentInfo = resolveAgentInfo(agent);
        if (agent != null && !agent.isBlank() && agentInfo == null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorBody(
                    "Agent '" + agent + "' not found"));
        }

        String lookupKey = resolveLookupKey(resolvedFormId, surfaceId);
        if (agentInfo != null
                && AgentResourceAllow.actionForA2ui(agentInfo, lookupKey) == AgentResourceAllow.Action.DENY) {
            log.warn("a2ui template denied by agent policy: formId={}, agent={}", lookupKey, agent);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(errorBody(
                    "A2UI template '" + lookupKey + "' denied for agent '" + agent + "'"));
        }

        A2uiResourceIndex.TemplateLookup found = resolveTemplateLookup(lookupKey, agentInfo, bundleId);
        if (found == null) {
            log.warn("A2UI template not found: formId={}, surfaceId={}, agent={}, bundleId={}, a2uiDirs={}",
                    resolvedFormId, surfaceId, agent, bundleId, A2uiCatalogResolver.configuredBundleA2uiDirs());
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(errorBody(
                    "A2UI template '" + resolvedFormId + "' not found"));
        }

        try {
            JsonNode content = A2uiCatalogResolver.loadTemplateContent(Path.of(found.filepath()));
            ObjectNode out = A2uiTemplateJsonMapper.createObjectNode();
            out.put("formId", responseFormId(content, found.filepath(), resolvedFormId));
            if (found.bundleId() != null) {
                out.put("bundleId", found.bundleId());
            } else {
                out.putNull("bundleId");
            }
            out.set("content", content);
            // 成功响应：专用 mapper 预序列化，绕过宿主 WRITE_NUMBERS_AS_STRINGS
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(A2uiTemplateJsonMapper.writeValueAsString(out));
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

    private static String responseFormId(JsonNode content, String filepath, String fallback) {
        if (content != null) {
            JsonNode formIdNode = content.get("formId");
            if (formIdNode != null && formIdNode.isTextual() && !formIdNode.asText().isBlank()) {
                return formIdNode.asText().trim();
            }
            JsonNode catalogMeta = content.get("catalogMeta");
            if (catalogMeta != null && catalogMeta.isObject()) {
                JsonNode catalogFormId = catalogMeta.get("formId");
                if (catalogFormId != null && catalogFormId.isTextual() && !catalogFormId.asText().isBlank()) {
                    return catalogFormId.asText().trim();
                }
            }
        }
        if (filepath != null && !filepath.isBlank()) {
            return A2uiResourceService.templateIdFromPath(filepath);
        }
        return fallback;
    }

    private static AgentInfo resolveAgentInfo(String agent) {
        if (agent == null || agent.isBlank() || AgentService.INSTANCE == null) {
            return null;
        }
        Agent runtime = EffectiveAgentResolver.resolveRuntime(agent.trim());
        return runtime != null ? runtime.info() : null;
    }

    private static String resolveLookupKey(String formId, String surfaceId) {
        if (!A2uiFormIdResolver.isPlaceholderFormId(formId)) {
            return formId;
        }
        if (surfaceId != null && !surfaceId.isBlank()) {
            return surfaceId.trim();
        }
        return formId;
    }

    private static A2uiResourceIndex.TemplateLookup resolveTemplateLookup(
            String lookupKey, AgentInfo agentInfo, String bundleId) {
        if (agentInfo != null) {
            BundleAssets assets = RuntimeAssetsLoader.loadMergedFor(agentInfo);
            for (String candidate : A2uiCatalogResolver.lookupCandidates(lookupKey, assets)) {
                A2uiCatalogResolver.TemplateHit scoped = A2uiCatalogResolver.findTemplateInBundleAssets(
                        assets, candidate, agentInfo);
                if (scoped != null && matchesBundleFilter(scoped.bundleId, bundleId)) {
                    return new A2uiResourceIndex.TemplateLookup(
                            scoped.filePath.toString(), scoped.bundleId, null);
                }
            }
        }

        A2uiResourceIndex.Index index = A2uiResourceService.filteredIndex(bundleId);
        for (String candidate : A2uiCatalogResolver.lookupCandidates(lookupKey)) {
            A2uiResourceIndex.TemplateLookup found = A2uiResourceService.findTemplateByFormId(index, candidate);
            if (found != null) {
                return found;
            }
            A2uiCatalogResolver.TemplateHit fallback = A2uiCatalogResolver.findTemplate(candidate);
            if (fallback != null && matchesBundleFilter(fallback.bundleId, bundleId)) {
                return new A2uiResourceIndex.TemplateLookup(
                        fallback.filePath.toString(), fallback.bundleId, null);
            }
        }
        return null;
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
