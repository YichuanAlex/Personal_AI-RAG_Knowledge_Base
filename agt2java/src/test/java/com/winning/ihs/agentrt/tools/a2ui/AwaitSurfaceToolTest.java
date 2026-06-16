package com.winning.ihs.agentrt.tools.a2ui;

import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.core.bundle.BundleRuntime;
import com.winning.ihs.agentrt.core.bundle.BundleScopeService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.interact.FileInteractStore;
import com.winning.ihs.agentrt.core.interact.InteractRequest;
import com.winning.ihs.agentrt.core.interact.InteractService;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AwaitSurfaceToolTest {

    private AwaitSurfaceTool tool;
    private InteractService interactService;
    private BundleScopeService scopeService;
    private BundleRuntime runtime;
    private String originalRootDir;
    private String originalRepoRoot;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() throws Exception {
        // 配置 Bundle 环境
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRootDir = props.getRootDir();
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot("dspace");
        props.getDgSpace().getSystem().setUrl(null);
        props.getDgSpace().getAgents().setUrl(null);
        props.getDgSpace().getDoppel().setBaseUrl(null);

        // 创建 a2ui 目录和模板文件
        Path a2uiDir = tempDir.resolve("dspace/system/a2ui");
        Files.createDirectories(a2uiDir);
        Files.writeString(a2uiDir.resolve("1.资格审核单.json"),
                "{\"formId\":\"1.资格审核单\",\"surfaceId\":\"illness_summary\",\"catalogMeta\":{\"mode\":\"blocking\"}}");
        Files.writeString(a2uiDir.resolve("8.门诊记录.json"),
                "{\"formId\":\"8.门诊记录\",\"surfaceId\":\"outpatient_records\",\"catalogMeta\":{\"mode\":\"display\"}}");
        Files.writeString(a2uiDir.resolve("5.会诊记录录入.json"),
                "{\"formId\":\"5.会诊记录录入\",\"surfaceId\":\"consult_opinion_entry\",\"catalogMeta\":{\"mode\":\"blocking\"}}");

        runtime = new BundleRuntime();
        scopeService = new BundleScopeService();

        new GlobalBus();
        interactService = new InteractService();
        Field storeField = InteractService.class.getDeclaredField("store");
        storeField.setAccessible(true);
        storeField.set(interactService, new FileInteractStore(tempDir));

        ContextHolder.set(new InteractRequest.ToolContext());
        ContextHolder.setSessionID("test-session-await");

        tool = new AwaitSurfaceTool();
    }

    @AfterEach
    void tearDown() {
        ContextHolder.set(null);
        ContextHolder.setSessionID(null);
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(originalRootDir);
        props.getDgSpace().setRepoRoot(originalRepoRoot);
        scopeService.invalidateAll();
    }

    @Nested
    class Execution {

        @Test
        void rendersSurfaceAndSuspends() {
            Map<String, Object> result = tool.awaitSurface("illness_summary", "1.资格审核单", null, null);

            assertThat(result).containsEntry("__suspend", true);
        }

        @Test
        void redirectsToDisplayForDisplayModeForm() {
            // "8.门诊记录" (surfaceId: outpatient_records) 是 mode=display 的模板
            Map<String, Object> result = tool.awaitSurface("outpatient_records", "8.门诊记录", null, null);

            assertThat(result).doesNotContainKey("__suspend");
            assertThat((String) result.get("output")).contains("<a2ui-surface");
            assertThat((String) result.get("output")).contains("outpatient_records");
        }

        @Test
        void handlesNullSurfaceId() {
            Map<String, Object> result = tool.awaitSurface("consult_opinion_entry", null, null, null);

            assertThat(result).containsEntry("__suspend", true);
        }

        @Test
        void handlesNullHeader() {
            Map<String, Object> result = tool.awaitSurface("consult_opinion_entry", "5.会诊记录录入", null, null);

            assertThat(result).containsEntry("__suspend", true);
        }

        @Test
        void surfaceIsPersistedInStore() {
            tool.awaitSurface("consult_opinion_entry", "5.会诊记录录入", null, null);

            var requests = interactService.listBySession("test-session-await");
            assertThat(requests).isNotEmpty();
            assertThat(requests.stream().anyMatch(r -> "surface".equals(r.getType()))).isTrue();
        }
    }

    @Nested
    class SessionIdFallback {

        @Test
        void usesUnknownWhenSessionIdNotSet() {
            ContextHolder.setSessionID(null);

            Map<String, Object> result = tool.awaitSurface("illness_summary", "1.资格审核单", null, null);

            assertThat(result).containsEntry("__suspend", true);
        }
    }
}
