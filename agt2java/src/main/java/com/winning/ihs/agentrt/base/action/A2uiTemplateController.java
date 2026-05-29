package com.winning.ihs.agentrt.base.action;

import com.fasterxml.jackson.databind.JsonNode;
import com.winning.ihs.agentrt.tools.interact.A2uiCatalogResolver;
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

    @GetMapping("/a2ui-template/{formId}")
    public ResponseEntity<Map<String, Object>> getTemplate(@PathVariable String formId) {
        A2uiCatalogResolver.TemplateHit hit = A2uiCatalogResolver.findTemplate(formId);
        if (hit == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
                    "data", null,
                    "errors", List.of(Map.of("message", "A2UI template '" + formId + "' not found")),
                    "success", false
            ));
        }
        try {
            JsonNode content = A2uiCatalogResolver.loadTemplateContent(hit.filePath);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("formId", formId);
            out.put("bundleId", hit.bundleId);
            out.put("content", content);
            return ResponseEntity.ok(out);
        } catch (java.io.IOException | RuntimeException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
                    "data", null,
                    "errors", List.of(Map.of("message", "A2UI template '" + formId + "' is corrupted")),
                    "success", false
            ));
        }
    }

    /** @deprecated a2uiParams 推理已迁移到 agent session 内（通过 get_a2ui_template_info + data 参数），此端点仅保留兼容空 stub */
    @PostMapping("/a2ui-template/reasoning")
    public Map<String, Object> reasoning(@RequestBody(required = false) Map<String, Object> body) {
        return Map.of("values", Map.of(), "errors", List.of());
    }
}

