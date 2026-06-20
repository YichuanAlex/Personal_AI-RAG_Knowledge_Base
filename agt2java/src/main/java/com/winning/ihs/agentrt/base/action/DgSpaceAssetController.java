package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.asset.dgspace.DgspaceService;
import com.winning.ihs.agentrt.asset.dgspace.DgSpacePaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

/**
 * 数字空间静态资源 — 头像等放在 doppel/agents 各自目录，经此路由只读输出。
 */
@RestController
@RequestMapping("/dgspace")
public class DgSpaceAssetController {

    private static final Logger log = LoggerFactory.getLogger(DgSpaceAssetController.class);
    private static final Set<String> ALLOWED_EXT = Set.of(".svg", ".png", ".jpg", ".jpeg", ".webp", ".gif");

    @GetMapping("/asset")
    public ResponseEntity<Resource> asset(@RequestParam String path) {
        if (path == null || path.isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        String normalized = path.replace('\\', '/').trim();
        while (normalized.startsWith("/")) normalized = normalized.substring(1);
        if (normalized.contains("..")) {
            return ResponseEntity.badRequest().build();
        }

        String lower = normalized.toLowerCase();
        boolean allowed = ALLOWED_EXT.stream().anyMatch(lower::endsWith);
        if (!allowed) {
            return ResponseEntity.badRequest().build();
        }

        DgspaceService svc = DgspaceService.view(AgentRTProp.INSTANCE);
        if (svc == null || svc.repoRoot() == null) {
            return ResponseEntity.notFound().build();
        }
        Path repoRoot = svc.repoRoot().toAbsolutePath().normalize();
        Path target = repoRoot.resolve(normalized).normalize();
        if (!target.startsWith(repoRoot) || !Files.isRegularFile(target)) {
            return ResponseEntity.notFound().build();
        }

        String repoRelative = repoRoot.relativize(target).toString().replace('\\', '/');
        if (!isAllowedAssetPath(repoRelative)) {
            log.warn("Blocked dgspace asset path: {}", repoRelative);
            return ResponseEntity.notFound().build();
        }

        try {
            String contentType = Files.probeContentType(target);
            MediaType mediaType = contentType != null
                    ? MediaType.parseMediaType(contentType)
                    : MediaType.APPLICATION_OCTET_STREAM;
            Resource resource = new FileSystemResource(target);
            return ResponseEntity.ok()
                    .header(HttpHeaders.CACHE_CONTROL, "public, max-age=3600")
                    .contentType(mediaType)
                    .body(resource);
        } catch (Exception e) {
            log.warn("Failed to serve dgspace asset {}: {}", target, e.getMessage());
            return ResponseEntity.internalServerError().build();
        }
    }

    private static boolean isAllowedAssetPath(String repoRelative) {
        return repoRelative.startsWith("doppel/")
                || repoRelative.startsWith("agents/")
                || repoRelative.startsWith("groups/");
    }
}
