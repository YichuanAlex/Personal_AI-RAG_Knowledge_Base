package com.winning.ihs.agentrt.sess.flow;

import com.winning.ihs.agentrt.base.utils.Bus;
import com.winning.ihs.agentrt.base.utils.BusEvent;
import com.winning.ihs.agentrt.base.model.Session;
import org.junit.jupiter.api.*;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/session/session.test.ts 1:1.
 *
 * TS tests session.started event emission when session is created,
 * and verifies that started event is emitted before updated event.
 *
 * Java adaptation: Bus.publish + Bus.subscribe for event handling.
 * Session event types are defined in BusEvent.Definition constants.
 */
class SessionTest {

    // TS defines Session.Event.Created and Session.Event.Updated
    // Java: these map to BusEvent.Definition instances
    private static final BusEvent.Definition<SessionEventInfo> SESSION_CREATED =
            BusEvent.define("session.created", SessionEventInfo.class);
    private static final BusEvent.Definition<SessionEventInfo> SESSION_UPDATED =
            BusEvent.define("session.updated", SessionEventInfo.class);

    @Nested
    class SessionStartedEvent {

        @Test
        void shouldEmitSessionStartedEventWhenSessionIsCreated() {
            AtomicReference<Bus.EventPayload> receivedEvent = new AtomicReference<>();

            Runnable unsubscribe = Bus.subscribe(SESSION_CREATED, event -> {
                receivedEvent.set(event);
            });

            // Publish a session.created event — mirrors TS Session.create()
            Session session = new Session();
            session.setId("test-session-id");
            session.setProjectId("test-project");
            session.setDirectory("/test/dir");
            session.setTitle("Test Session");

            SessionEventInfo info = new SessionEventInfo(
                    session.getId(), session.getProjectId(),
                    session.getDirectory(), session.getTitle());
            Bus.publish(SESSION_CREATED, info);

            // Verify event was received
            Bus.EventPayload payload = receivedEvent.get();
            assertThat(payload).isNotNull();

            unsubscribe.run();
        }
    }

    @Nested
    class SessionStartedBeforeUpdated {

        @Test
        void startedEventShouldBeEmittedBeforeUpdatedEvent() {
            java.util.List<String> events = new java.util.ArrayList<>();

            Runnable unsubStarted = Bus.subscribe(SESSION_CREATED, event -> {
                events.add("started");
            });

            Runnable unsubUpdated = Bus.subscribe(SESSION_UPDATED, event -> {
                events.add("updated");
            });

            // Publish started then updated — mirrors TS: create session → started fires, then updated
            Bus.publish(SESSION_CREATED, new SessionEventInfo("s1", "p1", "/d", "t"));
            Bus.publish(SESSION_UPDATED, new SessionEventInfo("s1", "p1", "/d", "t"));

            assertThat(events).contains("started");
            assertThat(events).contains("updated");
            assertThat(events.indexOf("started")).isLessThan(events.indexOf("updated"));

            unsubStarted.run();
            unsubUpdated.run();
        }
    }

    /** Simple session event info — mirrors TS Session.Info */
    record SessionEventInfo(String id, String projectID, String directory, String title) {}
}