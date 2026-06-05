package com.winning.ihs.agentrt.base.action;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.tools.interact.A2uiCatalogResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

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
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** formId 含 `.`（如 4.排班确认）时必须用 `{formId:.+}`，否则 Spring 可能只匹配到 `4` */
    @GetMapping("/a2ui-template/{formId:.+}")
    public ResponseEntity<Map<String, Object>> getTemplate(@PathVariable("formId") String formId) {
        String resolvedFormId = formId != null ? formId.trim() : "";
        log.debug("A2UI template request formId={}", resolvedFormId);
        A2uiCatalogResolver.TemplateHit hit = A2uiCatalogResolver.findTemplate(resolvedFormId);
        if (hit == null) {
            log.warn("A2UI template not found: {}, a2uiDirs={}",
                    resolvedFormId, A2uiCatalogResolver.configuredBundleA2uiDirs());
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(errorBody(
                    "A2UI template '" + resolvedFormId + "' not found"));
        }
        try {
            JsonNode content = A2uiCatalogResolver.loadTemplateContent(hit.filePath);
            Object contentBody = MAPPER.convertValue(content, Object.class);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("formId", hit.meta.formId);
            out.put("bundleId", hit.bundleId);
            out.put("content", contentBody);
            out.put("success", true);
            return ResponseEntity.ok(out);
        } catch (Exception e) {
            log.error("Failed to load A2UI template {} from {}: {}",
                    resolvedFormId, hit.filePath, e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(errorBody(
                    "A2UI template '" + resolvedFormId + "' is corrupted: "
                            + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName())));
        }
    }

    private static Map<String, Object> errorBody(String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("data", null);
        body.put("errors", List.of(Map.of("message", message)));
        body.put("success", false);
        return body;
    }

    /** @deprecated a2uiParams 推理已迁移到 agent session 内（通过 get_a2ui_template_info + data 参数），此端点仅保留兼容空 stub */
    @PostMapping("/a2ui-template/reasoning")
    public Map<String, Object> reasoning(@RequestBody(required = false) Map<String, Object> body) {
        return Map.of("values", Map.of(), "errors", List.of());
    }
}

