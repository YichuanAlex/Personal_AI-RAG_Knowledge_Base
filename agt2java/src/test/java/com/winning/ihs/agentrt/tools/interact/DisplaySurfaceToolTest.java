package com.winning.ihs.agentrt.tools.interact;

import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import com.winning.ihs.agentrt.core.interact.FileInteractStore;
import com.winning.ihs.agentrt.core.interact.InteractRequest;
import com.winning.ihs.agentrt.core.interact.InteractService;
import com.winning.ihs.agentrt.testsupport.A2uiTestFixtures;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DisplaySurfaceToolTest {

    private DisplaySurfaceTool tool;
    private InteractService interactService;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() throws Exception {
        A2uiTestFixtures.installStandardCatalog(tempDir);
        new GlobalBus();
        interactService = new InteractService();
        Field storeField = InteractService.class.getDeclaredField("store");
        storeField.setAccessible(true);
        storeField.set(interactService, new FileInteractStore(tempDir.resolve("interact")));

        ContextHolder.set(new InteractRequest.ToolContext());
        ContextHolder.setSessionID("test-session-display");

        tool = new DisplaySurfaceTool();
    }

    @AfterEach
    void tearDown() {
        ContextHolder.set(null);
        ContextHolder.setSessionID(null);
    }

    @Nested
    class Execution {

        @Test
        void displaysSurfaceWithoutSuspending() {
            // "8.门诊记录" (surfaceId: outpatient_records) 是 mode=display 的模板
            Map<String, Object> result = tool.displaySurface("outpatient_records", "8.门诊记录", null);

            assertThat(result).doesNotContainKey("__suspend");
            assertThat((String) result.get("output")).contains("<a2ui-surface");
            assertThat((String) result.get("output")).contains("outpatient_records");
            var requests = interactService.listBySession("test-session-display");
            assertThat(requests).isNotEmpty();
            assertThat(requests.stream().anyMatch(r -> "surface".equals(r.getType()))).isTrue();
        }

        @Test
        void handlesNullSurfaceId() {
            Map<String, Object> result = tool.displaySurface(null, null, null);

            assertThat(result).containsEntry("__suspend", true);
        }

        @Test
        void handlesNullHeader() {
            Map<String, Object> result = tool.displaySurface("illness_summary", "1.资格审核单", null);

            assertThat(result).containsEntry("__suspend", true);
        }

        @Test
        void surfaceIsPersistedInStore() {
            tool.displaySurface("illness_summary", "1.资格审核单", null);

            var requests = interactService.listBySession("test-session-display");
            assertThat(requests).isNotEmpty();
            assertThat(requests.stream().anyMatch(r -> "surface".equals(r.getType()))).isTrue();
        }
    }

    @Nested
    class SessionIdFallback {

        @Test
        void usesUnknownWhenSessionIdNotSet() {
            ContextHolder.setSessionID(null);

            Map<String, Object> result = tool.displaySurface("illness_summary", "1.资格审核单", null);

            assertThat(result).containsEntry("__suspend", true);
        }
    }
}