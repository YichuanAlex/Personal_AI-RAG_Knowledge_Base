package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.agtdto.ShareCreateRequest;
import com.winning.ihs.agentrt.base.model.ShareSaved;
import org.junit.jupiter.api.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
    * ShareController 测试
 */
class ShareControllerTest {

    private ShareController controller;

    @BeforeEach
    void setUp() {
        controller = new ShareController();
    }

    @Nested
    class ControllerInstantiation {

        @Test
        void controllerShouldBeInstantiable() {
            assertThat(controller).isNotNull();
        }
    }

    @Nested
    class ShareCreateRequestStructure {

        @Test
        void shouldHaveAllRequiredFields() {
            ShareCreateRequest req = new ShareCreateRequest();
            req.setSessionID("test-session");
            req.setUser_id("usr_default");
            req.setMessage_id("msg_001");
            req.setAllow_continue_ask(true);

            assertThat(req.getSessionID()).isEqualTo("test-session");
            assertThat(req.getUser_id()).isEqualTo("usr_default");
            assertThat(req.getMessage_id()).isEqualTo("msg_001");
            assertThat(req.getAllow_continue_ask()).isTrue();
        }

        @Test
        void shouldAllowNullOptionalFields() {
            ShareCreateRequest req = new ShareCreateRequest();
            req.setSessionID("minimal-session");

            assertThat(req.getUser_id()).isNull();
            assertThat(req.getMessage_id()).isNull();
            assertThat(req.getAllow_continue_ask()).isNull();
        }
    }

    @Nested
    class ShareSavedModelStructure {

        @Test
        void shouldHaveAllGetterSetters() {
            ShareSaved saved = new ShareSaved();
            saved.setId("sav_123");
            saved.setUserId("usr_default");
            saved.setShareId("shr_456");
            saved.setTitle("Test saved share");
            saved.setCreatedAt(java.time.Instant.now());

            assertThat(saved.getId()).isEqualTo("sav_123");
            assertThat(saved.getUserId()).isEqualTo("usr_default");
            assertThat(saved.getShareId()).isEqualTo("shr_456");
            assertThat(saved.getTitle()).isEqualTo("Test saved share");
            assertThat(saved.getCreatedAt()).isNotNull();
        }
    }

}