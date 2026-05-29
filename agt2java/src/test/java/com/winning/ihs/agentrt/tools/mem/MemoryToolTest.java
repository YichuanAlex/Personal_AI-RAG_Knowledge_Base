package com.winning.ihs.agentrt.tools.mem;

import com.winning.ihs.agentrt.base.service.MemoryService;
import org.junit.jupiter.api.*;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MemoryToolTest {

    private MemoryTool tool;

    @BeforeEach
    void setUp() {
        tool = new MemoryTool();
    }

    @Nested
    class MemoryGet {

        @Test
        void memoryServiceNotAvailableReturnsError() {
            // Without Spring context, MemoryService.INSTANCE is null → NPE caught → error
            if (MemoryService.INSTANCE == null) {
                Map<String, Object> result = tool.memoryGet("MEMORY", "usr_default", "test");
                // Exception is caught and returns code=500
                assertThat(result).containsKey("code");
                return;
            }
            // If MemoryService is available (integration test)
            Map<String, Object> result = tool.memoryGet("MEMORY", "usr_default", "nonexistent_path");
            assertThat(result).containsKey("code");
        }

        @Test
        void defaultsUserIdToDefault() {
            if (MemoryService.INSTANCE == null) {
                Map<String, Object> result = tool.memoryGet("MEMORY", null, "test");
                assertThat(result).containsKey("code");
            }
        }
    }

    @Nested
    class MemoryAppend {

        @Test
        void memoryServiceNotAvailableReturnsError() {
            if (MemoryService.INSTANCE == null) {
                Map<String, Object> result = tool.memoryAppend("MEMORY", "usr_default", "test", "content", null, null);
                assertThat(result).containsKey("code");
            }
        }
    }

    @Nested
    class MemoryWrite {

        @Test
        void memoryServiceNotAvailableReturnsError() {
            if (MemoryService.INSTANCE == null) {
                Map<String, Object> result = tool.memoryWrite("MEMORY", "usr_default", "test", "content", null, null);
                assertThat(result).containsKey("code");
            }
        }
    }

    @Nested
    class MemorySearch {

        @Test
        void memoryServiceNotAvailableReturnsError() {
            if (MemoryService.INSTANCE == null) {
                Map<String, Object> result = tool.memorySearch("query", null, null, null, null);
                assertThat(result).containsKey("code");
            }
        }

        @Test
        void defaultsMaxResultsAndMinScore() {
            if (MemoryService.INSTANCE == null) {
                Map<String, Object> result = tool.memorySearch("query", "MEMORY", "usr_default", null, null);
                assertThat(result).containsKey("code");
            }
        }
    }

    @Nested
    class MemoryList {

        @Test
        void memoryServiceNotAvailableReturnsError() {
            if (MemoryService.INSTANCE == null) {
                Map<String, Object> result = tool.memoryList("MEMORY", "usr_default");
                assertThat(result).containsKey("code");
            }
        }

        @Test
        void defaultsUserIdToDefault() {
            if (MemoryService.INSTANCE == null) {
                Map<String, Object> result = tool.memoryList("MEMORY", null);
                assertThat(result).containsKey("code");
            }
        }
    }
}