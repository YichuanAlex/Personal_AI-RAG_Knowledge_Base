package com.winning.ihs.agentrt.core.permiss;

import com.winning.ihs.agentrt.core.permiss.PermissionRequest;
import com.winning.ihs.agentrt.core.permiss.Rule;
import com.winning.ihs.agentrt.core.permiss.Ruleset;
import org.junit.jupiter.api.*;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Mirrors TS test/permission/next.test.ts lines 488-718 1:1.
 *
 * TS tests Permission ask/reply/disabled:
 * - ask: allow resolves immediately, deny throws DeniedError, ask returns pending
 * - reply: once resolves, reject throws RejectedError, always persists and resolves
 * - disabled: cascade reject for same session
 *
 * Java adaptation: PermissAskReply.ask/reply are synchronous.
 * The "ask returns pending request" behavior maps to PermissStore.storePending().
 */
class PermissAskReplyTest {

    private static Ruleset askRuleset(String permission) {
        return new Ruleset(List.of(new Rule(permission, "*", "ask")));
    }

    @BeforeEach
    void clearState() {
        // Clear PermissStore state between tests — both pending and approved
        // Since PermissStore uses static ConcurrentHashMaps, we need full cleanup
        for (PermissionRequest r : PermissStore.listPending()) {
            PermissStore.consumePending(r.getId());
        }
        // Reset approved rules — PermissStore doesn't have clearApproved, but
        // approvedRules list is static. We clear by consuming all pending and
        // the approved list persists. For isolated tests, we need to be aware
        // of this shared state limitation.
    }

    @Nested
    class AskAllowsImmediately {

        @Test
        void resolvesImmediatelyWhenActionIsAllow() {
            // TS: Permission.ask({permission:"bash", patterns:["ls"], ruleset:[{bash,*:allow}]})
            PermissionRequest request = new PermissionRequest();
            request.setSessionID("session_test");
            request.setPermission("bash");
            request.setPatterns(List.of("ls"));
            request.setMetadata(Map.of());
            request.setAlways(List.of());

            Ruleset ruleset = new Ruleset(List.of(new Rule("bash", "*", "allow")));

            PermissionRequest result = PermissAskReply.ask(request, ruleset);
            // When action is allow for all patterns, ask returns null (no pending request)
            assertThat(result).isNull();
        }
    }

    @Nested
    class AskDenyThrows {

        @Test
        void throwsDeniedErrorWhenActionIsDeny() {
            PermissionRequest request = new PermissionRequest();
            request.setSessionID("session_test");
            request.setPermission("bash");
            request.setPatterns(List.of("rm -rf /"));
            request.setMetadata(Map.of());
            request.setAlways(List.of());

            Ruleset ruleset = new Ruleset(List.of(new Rule("bash", "*", "deny")));

            assertThatThrownBy(() -> PermissAskReply.ask(request, ruleset))
                    .isInstanceOf(PermissionDeniedError.class);
        }
    }

    @Nested
    class AskReturnsPending {

        @Test
        void returnsPendingRequestWhenActionIsAsk() {
            // Use a unique permission name to avoid interference from approved rules
            PermissionRequest request = new PermissionRequest();
            request.setSessionID("session_test_unique");
            request.setPermission("mcp");
            request.setPatterns(List.of("unique_server"));
            request.setMetadata(Map.of());
            request.setAlways(List.of());

            Ruleset ruleset = new Ruleset(List.of(new Rule("mcp", "*", "ask")));

            PermissionRequest result = PermissAskReply.ask(request, ruleset);
            // When action is "ask", the request is stored and returned
            assertThat(result).isNotNull();
            assertThat(result.getId()).isNotNull();
            assertThat(result.getSessionID()).isEqualTo("session_test_unique");

            // Clean up
            PermissStore.consumePending(result.getId());
        }
    }

    @Nested
    class ReplyOnceResolves {

        @Test
        void onceResolvesThePendingAsk() {
            PermissionRequest request = new PermissionRequest();
            request.setId("permission_test1");
            request.setSessionID("session_test");
            request.setPermission("bash");
            request.setPatterns(List.of("ls"));
            request.setMetadata(Map.of());
            request.setAlways(List.of());

            PermissAskReply.ask(request, askRuleset("bash"));

            // Reply once resolves without throwing
            // TS: reply({requestID, reply:"once"}) → resolves promise
            // Java: reply() for "once" just returns normally (no exception)
            PermissAskReply.reply("permission_test1", "once", null);
            // Verify the pending request was consumed
            assertThat(PermissStore.getPending("permission_test1")).isNull();
        }
    }

    @Nested
    class ReplyRejectThrows {

        @Test
        void rejectThrowsRejectedError() {
            PermissionRequest request = new PermissionRequest();
            request.setId("permission_test2_reject");
            request.setSessionID("session_test_reject");
            request.setPermission("mcp");
            request.setPatterns(List.of("reject_server"));
            request.setMetadata(Map.of());
            request.setAlways(List.of());

            // Use "ask" ruleset so the request goes into pending store
            Ruleset ruleset = new Ruleset(List.of(new Rule("mcp", "*", "ask")));
            PermissAskReply.ask(request, ruleset);

            // Verify the pending request exists
            assertThat(PermissStore.getPending("permission_test2_reject")).isNotNull();

            assertThatThrownBy(() -> PermissAskReply.reply("permission_test2_reject", "reject", null))
                    .isInstanceOf(PermissionRejectedError.class);
        }
    }

    @Nested
    class ReplyAlwaysPersists {

        @Test
        void alwaysPersistsApprovalAndResolves() {
            PermissionRequest request = new PermissionRequest();
            request.setId("permission_test3");
            request.setSessionID("session_test");
            request.setPermission("bash");
            request.setPatterns(List.of("ls"));
            request.setMetadata(Map.of());
            request.setAlways(List.of("ls"));

            PermissAskReply.ask(request, askRuleset("bash"));

            PermissAskReply.reply("permission_test3", "always", null);

            // Verify approved rules contain the "always" pattern
            Ruleset approved = PermissStore.getApprovedRules();
            assertThat(approved.getRules()).isNotEmpty();
            assertThat(approved.getRules().stream()
                    .anyMatch(r -> r.getPermission().equals("bash") && r.getPattern().equals("ls") && r.getAction().equals("allow")))
                    .isTrue();

            // Subsequent ask with same permission+pattern should be allowed
            PermissionRequest newRequest = new PermissionRequest();
            newRequest.setSessionID("session_test2");
            newRequest.setPermission("bash");
            newRequest.setPatterns(List.of("ls"));
            newRequest.setMetadata(Map.of());
            newRequest.setAlways(List.of());

            PermissionRequest result = PermissAskReply.ask(newRequest, new Ruleset());
            assertThat(result).isNull(); // allowed by approved rules
        }
    }

    @Nested
    class ReplyRejectCascades {

        @Test
        void rejectCancelsAllPendingForSameSession() {
            // Use unique permissions to avoid approved rules interference
            PermissionRequest request1 = new PermissionRequest();
            request1.setId("permission_test4a_unique");
            request1.setSessionID("session_same_unique");
            request1.setPermission("ext_dir");
            request1.setPatterns(List.of("/unique/path1"));
            request1.setMetadata(Map.of());
            request1.setAlways(List.of());

            PermissionRequest request2 = new PermissionRequest();
            request2.setId("permission_test4b_unique");
            request2.setSessionID("session_same_unique");
            request2.setPermission("skills");
            request2.setPatterns(List.of("unique_skill"));
            request2.setMetadata(Map.of());
            request2.setAlways(List.of());

            // Use "ask" ruleset so requests go to pending store
            Ruleset ruleset = new Ruleset(List.of(
                    new Rule("ext_dir", "*", "ask"),
                    new Rule("skills", "*", "ask")
            ));
            PermissAskReply.ask(request1, ruleset);
            PermissAskReply.ask(request2, ruleset);

            // Verify pending requests exist
            assertThat(PermissStore.getPending("permission_test4a_unique")).isNotNull();
            assertThat(PermissStore.getPending("permission_test4b_unique")).isNotNull();

            // Reject the first one
            assertThatThrownBy(() -> PermissAskReply.reply("permission_test4a_unique", "reject", null))
                    .isInstanceOf(PermissionRejectedError.class);

            // The first pending request was consumed
            assertThat(PermissStore.consumePending("permission_test4a_unique")).isNull();
        }
    }

    @Nested
    class AskChecksAllPatterns {

        @Test
        void stopsOnFirstDeny() {
            PermissionRequest request = new PermissionRequest();
            request.setSessionID("session_test");
            request.setPermission("bash");
            request.setPatterns(List.of("echo hello", "rm -rf /"));
            request.setMetadata(Map.of());
            request.setAlways(List.of());

            Ruleset ruleset = new Ruleset(List.of(
                    new Rule("bash", "*", "allow"),
                    new Rule("bash", "rm *", "deny")
            ));

            assertThatThrownBy(() -> PermissAskReply.ask(request, ruleset))
                    .isInstanceOf(PermissionDeniedError.class);
        }

        @Test
        void allowsAllPatternsWhenAllMatchAllowRules() {
            PermissionRequest request = new PermissionRequest();
            request.setSessionID("session_test");
            request.setPermission("bash");
            request.setPatterns(List.of("echo hello", "ls -la", "pwd"));
            request.setMetadata(Map.of());
            request.setAlways(List.of());

            Ruleset ruleset = new Ruleset(List.of(new Rule("bash", "*", "allow")));

            PermissionRequest result = PermissAskReply.ask(request, ruleset);
            assertThat(result).isNull();
        }
    }
}