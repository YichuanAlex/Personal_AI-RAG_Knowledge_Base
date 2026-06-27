package com.winning.ihs.agentic.modules.memory;

import com.winning.ihs.agentic.common.exception.AppException;
import com.winning.ihs.agentic.modules.memory.dto.MemoryCreateRequest;
import com.winning.ihs.agentic.modules.memory.dto.MemoryListRequest;
import com.winning.ihs.agentic.modules.memory.dto.MemoryView;
import com.winning.ihs.agentrt.base.api.MemoryApi;
import com.winning.ihs.agentrt.base.api.MemoryApiHolder;
import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.core.memory.MemoryType;
import com.winning.ihs.agentrt.tools.mem.MemoryListResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MemoryManagementServiceTest {

    private MemoryApi memoryApi;
    private MemoryManagementService service;

    @BeforeEach
    void setUp() {
        memoryApi = mock(MemoryApi.class);
        MemoryApiHolder.INSTANCE = memoryApi;
        service = new MemoryManagementService();
    }

    @AfterEach
    void tearDown() {
        MemoryApiHolder.INSTANCE = null;
    }

    @Test
    void summaryMapsCounts() {
        when(memoryApi.summary(eq("1776648119377593"), eq("/tmp/ws"))).thenReturn(Map.of(
                "totalMemoryCount", 3,
                "globalCount", 2,
                "workspaceCount", 1,
                "longTermCount", 2,
                "types", Map.of("PREFERENCE", 1)));

        var view = service.summary("/tmp/ws", "1776648119377593");

        assertThat(view.getTotalMemoryCount()).isEqualTo(3);
        assertThat(view.getGlobalCount()).isEqualTo(2);
    }

    @Test
    void listUsesTabFilter() {
        Memory memory = sampleMemory("m1", MemoryType.PREFERENCE, "");
        when(memoryApi.listVisible(eq("1776648119377593"), eq("default"), any()))
                .thenReturn(new MemoryListResult(List.of(memory), 1));

        MemoryListRequest req = new MemoryListRequest();
        req.setDirectory("default");
        req.setUserId("1776648119377593");
        req.setTab("preference");

        var page = service.list(req);

        assertThat(page.content()).hasSize(1);
        assertThat(page.content().get(0).getTypeLabel()).isEqualTo("偏好");
        assertThat(page.content().get(0).getMountLabel()).isEqualTo("全局");
    }

    @Test
    void throws503WhenMemoryApiUnavailable() {
        MemoryApiHolder.INSTANCE = null;
        assertThatThrownBy(() -> service.summary("default", null))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }

    @Test
    void parseTabOrTypeMapsHabitToPractice() {
        assertThat(MemoryManagementService.parseTabOrType("habit")).isEqualTo(MemoryType.PRACTICE);
    }

    private static Memory sampleMemory(String id, MemoryType type, String scope) {
        Memory memory = new Memory();
        memory.setId(id);
        memory.setUserId("usr_default");
        memory.setType(type);
        memory.setWorkspaceScope(scope);
        memory.setContent("hello memory content");
        memory.setStatus("ACTIVE");
        memory.setConfidence(1.0);
        memory.setCreatedAt(Instant.now());
        memory.setUpdatedAt(Instant.now());
        return memory;
    }
}
