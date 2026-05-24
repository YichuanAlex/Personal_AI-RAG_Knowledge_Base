package com.winning.ihs.agentrt.base.server;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/memory/request-ctx.test.ts 1:1.
 *
 * NOTE: TS uses AsyncLocalStorage (provide + callback), Java uses ThreadLocal (setCurrent/clear).
 * Tests are adapted to the Java API:
 * - TS: RequestCtx.provide({userId: "x"}, () => { RequestCtx.userId() })
 * - Java: RequestCtx.setCurrent(sessionId, userId, providerId) / RequestCtx.clear()
 *
 * The TS "nested contexts override" test doesn directly apply since Java ThreadLocal
 * doesn't have auto-restore semantics. We test set/clear/get lifecycle instead.
 */
class RequestCtxTest {

    @AfterEach
    void tearDown() {
        RequestCtx.clear();
    }

    @Nested
    class ReturnsNullWhenNoContextIsActive {

        @Test
        void returnsNullForUserId() {
            assertThat(RequestCtx.currentUserId()).isNull();
        }

        @Test
        void returnsNullForSessionId() {
            assertThat(RequestCtx.currentSessionId()).isNull();
        }

        @Test
        void returnsNullForProviderId() {
            assertThat(RequestCtx.currentProviderId()).isNull();
        }

        @Test
        void getCurrentReturnsNull() {
            assertThat(RequestCtx.getCurrent()).isNull();
        }
    }

    @Nested
    class ProvidesAndReadsUserId {

        @Test
        void providesAndReadsUserId() {
            RequestCtx.setCurrent("session-1", "user-123", "provider-1");
            assertThat(RequestCtx.currentUserId()).isEqualTo("user-123");
            assertThat(RequestCtx.currentSessionId()).isEqualTo("session-1");
            assertThat(RequestCtx.currentProviderId()).isEqualTo("provider-1");
        }

        @Test
        void getCurrentReturnsContextObject() {
            RequestCtx.setCurrent("session-1", "user-123", "provider-1");
            RequestCtx ctx = RequestCtx.getCurrent();
            assertThat(ctx).isNotNull();
            assertThat(ctx.getUserId()).isEqualTo("user-123");
            assertThat(ctx.getSessionId()).isEqualTo("session-1");
            assertThat(ctx.getProviderId()).isEqualTo("provider-1");
        }
    }

    @Nested
    class ClearContext {

        @Test
        void clearRemovesContext() {
            RequestCtx.setCurrent("session-1", "user-123", "provider-1");
            assertThat(RequestCtx.currentUserId()).isEqualTo("user-123");

            RequestCtx.clear();
            assertThat(RequestCtx.currentUserId()).isNull();
        }

        @Test
        void clearWhenNoContextIsNoop() {
            RequestCtx.clear(); // no context set
            assertThat(RequestCtx.getCurrent()).isNull();
        }
    }

    @Nested
    class OverrideContext {

        @Test
        void settingNewContextOverridesPrevious() {
            RequestCtx.setCurrent("session-1", "user-outer", "provider-1");
            assertThat(RequestCtx.currentUserId()).isEqualTo("user-outer");

            RequestCtx.setCurrent("session-2", "user-inner", "provider-2");
            assertThat(RequestCtx.currentUserId()).isEqualTo("user-inner");
        }
    }

    @Nested
    class ThreadIsolation {

        @Test
        void contextIsThreadLocal() throws Exception {
            RequestCtx.setCurrent("session-main", "user-main", "provider-main");

            Thread thread = new Thread(() -> {
                // Different thread sees null context
                assertThat(RequestCtx.currentUserId()).isNull();

                // Can set its own context
                RequestCtx.setCurrent("session-thread", "user-thread", "provider-thread");
                assertThat(RequestCtx.currentUserId()).isEqualTo("user-thread");

                RequestCtx.clear();
            });
            thread.start();
            thread.join();

            // Main thread still has its original context
            assertThat(RequestCtx.currentUserId()).isEqualTo("user-main");
        }
    }
}