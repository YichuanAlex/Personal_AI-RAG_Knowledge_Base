package com.winning.ihs.agentic.modules.memory;

import com.winning.ihs.agentic.common.exception.AppException;
import com.winning.ihs.agentic.common.response.PageResponse;
import com.winning.ihs.agentic.modules.memory.mapper.AgenticMemoryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service("agenticMemoryService")
@RequiredArgsConstructor
public class MemoryService {

    private final AgenticMemoryMapper memoryMapper;

    private static final String LOCAL_USER = "local-user";

    // ── 1. directory ──

    public Map<String, Object> directory(String directory) {
        List<Map<String, Object>> aggregates = memoryMapper.aggregateMemoriesByDirectory(directory);

        Map<String, Object> types = new HashMap<>();
        int totalCount = 0;
        double totalConfidence = 0.0;
        int typeCount = 0;

        for (Map<String, Object> row : aggregates) {
            String memoryType = (String) row.get("memory_type");
            int count = ((Number) row.get("count")).intValue();
            double avgConf = ((Number) row.get("avg_confidence")).doubleValue();
            types.put(memoryType, count);
            totalCount += count;
            totalConfidence += avgConf;
            typeCount++;
        }

        double avgConfidence = typeCount > 0 ? totalConfidence / typeCount : 0.0;
        int archiveCount = memoryMapper.countArchives(directory);

        Map<String, Object> summary = new HashMap<>();
        summary.put("directory", directory);
        summary.put("types", types);
        summary.put("totalMemoryCount", totalCount);
        summary.put("avgConfidence", avgConfidence);
        summary.put("archiveCount", archiveCount);
        return summary;
    }

    // ── 2. list ──

    public PageResponse<Map<String, Object>> list(String directory, String keyword, String type,
                                                   int page, int size) {
        int offset = (page - 1) * size;
        int count = memoryMapper.countMemories(directory, keyword, type);
        List<Map<String, Object>> results = memoryMapper.listMemories(directory, keyword, type, size, offset);
        return PageResponse.of(results, count, page, size);
    }

    // ── 3. detail ──

    public Map<String, Object> detail(String id) {
        Map<String, Object> result = memoryMapper.findMemoryById(id);
        if (result == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Memory not found: " + id);
        }
        return result;
    }

    // ── 4. archives ──

    public PageResponse<Map<String, Object>> archives(String directory, int page, int size) {
        int offset = (page - 1) * size;
        int count = memoryMapper.countArchives(directory);
        List<Map<String, Object>> results = memoryMapper.listArchives(directory, size, offset);
        return PageResponse.of(results, count, page, size);
    }

    // ── 5. audits ──

    public List<Map<String, Object>> audits(String directory) {
        return memoryMapper.listAudits(directory, 100);
    }

    // ── 6. create ──

    @Transactional
    public Map<String, Object> create(String directory, String userId, String path, String content,
                                      String memoryType, String description, Double confidence,
                                      String source, String metadata) {
        String effectiveUserId = (userId != null && !userId.isBlank()) ? userId : LOCAL_USER;
        Double effectiveConfidence = (confidence != null) ? confidence : 0.5;

        String id = UUID.randomUUID().toString();

        Map<String, Object> payload = new HashMap<>();
        payload.put("id", id);
        payload.put("userId", effectiveUserId);
        payload.put("directory", directory);
        payload.put("path", path);
        payload.put("content", content);
        payload.put("memoryType", memoryType);
        payload.put("description", description);
        payload.put("confidence", effectiveConfidence);
        payload.put("source", source);
        payload.put("metadata", metadata);

        memoryMapper.insertMemory(payload);

        return memoryMapper.findMemoryById(id);
    }

    // ── 7. update ──

    @Transactional
    public Map<String, Object> update(String id, String content, String description, Double confidence) {
        Map<String, Object> existing = memoryMapper.findMemoryById(id);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Memory not found: " + id);
        }

        Map<String, Object> payload = new HashMap<>();
        payload.put("id", id);
        if (content != null) payload.put("content", content);
        if (description != null) payload.put("description", description);
        if (confidence != null) payload.put("confidence", confidence);

        memoryMapper.updateMemory(payload);

        return memoryMapper.findMemoryById(id);
    }

    // ── 8. delete ──

    @Transactional
    public void delete(String id) {
        Map<String, Object> existing = memoryMapper.findMemoryById(id);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Memory not found: " + id);
        }

        String directory = (String) existing.get("workspace_scope");
        String contentSnippet = existing.get("content") != null
                ? existing.get("content").toString().substring(0, Math.min(200, existing.get("content").toString().length()))
                : null;

        // Delete memory record
        memoryMapper.deleteMemory(id);

        // Insert audit log
        Map<String, Object> auditPayload = new HashMap<>();
        auditPayload.put("action", "delete");
        auditPayload.put("directory", directory);
        auditPayload.put("userId", LOCAL_USER);
        auditPayload.put("path", existing.get("path"));
        auditPayload.put("source", existing.get("source"));
        auditPayload.put("confidence", existing.get("confidence"));
        auditPayload.put("details", contentSnippet);

        memoryMapper.insertAuditLog(auditPayload);
    }
}
