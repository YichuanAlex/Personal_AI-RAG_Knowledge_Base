package com.winning.ihs.agentrt.core.interact;

import com.winning.ihs.agentrt.base.utils.GlobalBus;
import org.junit.jupiter.api.*;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
    * Interact 端到端测试 -- 验证 InteractService 的 request -> reply/reject 完整链路
    * 使用 FileInteractStore（文件系统存储），不依赖 PostgreSQL
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class InteractE2ETest {

    private static InteractService service;
    private static FileInteractStore store;
    private static Path tempDir;
    private static String repliedRequestID;
    private static String rejectedRequestID;

    @BeforeAll
    static void setup() throws Exception {
        // 创建临时目录作为 FileInteractStore 的存储根目录
        tempDir = Files.createTempDirectory("interact-e2e-test-");
        store = new FileInteractStore(tempDir);

        // 初始化 GlobalBus（InteractService.reply/reject 依赖它）
        new GlobalBus();

        service = new InteractService();
        // 通过反射注入 FileInteractStore，避免依赖 PostgreSQL
        Field storeField = InteractService.class.getDeclaredField("store");
        storeField.setAccessible(true);
        storeField.set(service, store);
    }

    @AfterAll
    static void cleanup() throws Exception {
        // 删除临时目录和所有测试文件
        if (tempDir != null && Files.exists(tempDir)) {
            Files.walk(tempDir)
                    .sorted(Comparator.reverseOrder())
                    .map(Path::toFile)
                    .forEach(File::delete);
        }
    }

    @Test
    @Order(1)
    void shouldCreateInteractRequest() {
        var toolCtx = new InteractRequest.ToolContext("msg_001", "call_001");
        var payload = Map.of("question", (Object) "What is your name?");
        var req = service.request("session_test_1", "question", payload, toolCtx, null);

        assertThat(req).isNotNull();
        assertThat(req.getRequestID()).isNotEmpty();
        assertThat(req.getRequestID()).startsWith("que_");
        assertThat(req.getStatus()).isEqualTo("pending");
        assertThat(req.getType()).isEqualTo("question");
        assertThat(req.getSessionID()).isEqualTo("session_test_1");
        assertThat(req.getPayload()).containsEntry("question", "What is your name?");
        assertThat(req.getToolContext().getMessageID()).isEqualTo("msg_001");
        assertThat(req.getToolContext().getCallID()).isEqualTo("call_001");
        repliedRequestID = req.getRequestID();
        System.out.println("[TEST] Created question request: " + repliedRequestID);
    }

    @Test
    @Order(2)
    void shouldListPendingRequests() {
        var pending = service.listPending();
        assertThat(pending).isNotEmpty();
        assertThat(pending.stream().anyMatch(r -> r.getRequestID().equals(repliedRequestID))).isTrue();
    }

    @Test
    @Order(3)
    void shouldReplyToRequest() {
        var data = Map.of("answer", (Object) "My name is Claude");
        boolean ok = service.reply(repliedRequestID, data);
        assertThat(ok).isTrue();

        // 验证 store 中的状态已更新
        var after = store.get(repliedRequestID);
        assertThat(after).isNotNull();
        assertThat(after.getStatus()).isEqualTo("replied");
        assertThat(after.getReplyData()).containsEntry("answer", "My name is Claude");
        assertThat(after.getRepliedAt()).isNotNull();
    }

    @Test
    @Order(4)
    void shouldNotFindRepliedInPendingList() {
        var pending = service.listBySession("session_test_1");
        assertThat(pending.stream().anyMatch(r -> r.getRequestID().equals(repliedRequestID))).isFalse();
    }

    @Test
    @Order(5)
    void shouldRejectDuplicateReply() {
        // 幂等：已处理的请求不能再 reply
        var data = Map.of("answer", (Object) "Duplicate");
        boolean ok = service.reply(repliedRequestID, data);
        assertThat(ok).isFalse();
    }

    @Test
    @Order(6)
    void shouldCreateAndRejectSurfaceRequest() {
        var toolCtx = new InteractRequest.ToolContext("msg_002", "call_002");
        var payload = Map.of("surfaceId", (Object) "test_form");
        var req = service.request("session_test_2", "surface", payload, toolCtx, "test_form");

        assertThat(req.getRequestID()).startsWith("sur_");
        assertThat(req.getType()).isEqualTo("surface");
        assertThat(req.getSurfaceId()).isEqualTo("test_form");
        assertThat(req.getStatus()).isEqualTo("pending");
        rejectedRequestID = req.getRequestID();
        System.out.println("[TEST] Created surface request: " + rejectedRequestID);

        // 拒绝该请求
        boolean ok = service.reject(rejectedRequestID);
        assertThat(ok).isTrue();

        // 验证状态
        var after = store.get(rejectedRequestID);
        assertThat(after).isNotNull();
        assertThat(after.getStatus()).isEqualTo("rejected");
    }

    @Test
    @Order(7)
    void shouldRejectDuplicateReject() {
        // 对已拒绝的请求再次 reject 应返回 false
        boolean ok = service.reject(rejectedRequestID);
        assertThat(ok).isFalse();
    }

    @Test
    @Order(8)
    void shouldListBySession() {
        // session_test_2 的请求已被 reject，不应出现在 pending 中
        var pending = service.listBySession("session_test_2");
        assertThat(pending.stream().anyMatch(r -> r.getRequestID().equals(rejectedRequestID))).isFalse();
    }

    @Test
    @Order(9)
    void shouldGetRequestFromStore() {
        var found = store.get(repliedRequestID);
        assertThat(found).isNotNull();
        assertThat(found.getStatus()).isEqualTo("replied");
    }

    @Test
    @Order(10)
    void shouldRemoveRequestFromStore() {
        var toolCtx = new InteractRequest.ToolContext("msg_004", "call_004");
        var payload = Map.of("question", (Object) "Temp request");
        var req = service.request("session_test_4", "question", payload, toolCtx, null);

        // 验证存在
        assertThat(store.get(req.getRequestID())).isNotNull();

        // 删除
        store.remove(req.getRequestID());

        // 验证已删除
        assertThat(store.get(req.getRequestID())).isNull();
    }
}