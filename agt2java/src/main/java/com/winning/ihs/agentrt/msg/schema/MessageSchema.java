package com.winning.ihs.agentrt.msg.schema;

import com.winning.ihs.agentrt.base.utils.BusEvent;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;

/**
 * Message bus event payloads — mirrors TS MessageSchema.ts event definitions.
 *
 * Runtime part updates use {@link com.winning.ihs.agentrt.chat.state.SseEventEmitter#emitPartUpdated};
 * {@link #PartUpdated} remains for typed Bus subscribers aligned with {@code message.part.updated}.
 */
public class MessageSchema {

    public static final BusEvent.Definition<MessageSchema.InfoEventPayload> Updated =
            BusEvent.define("message.updated", MessageSchema.InfoEventPayload.class);

    public static final BusEvent.Definition<MessageSchema.RemovedEventPayload> Removed =
            BusEvent.define("message.removed", MessageSchema.RemovedEventPayload.class);

    public static final BusEvent.Definition<MessageSchema.PartUpdatedEventPayload> PartUpdated =
            BusEvent.define("message.part.updated", MessageSchema.PartUpdatedEventPayload.class);

    public static final BusEvent.Definition<MessageSchema.PartRemovedEventPayload> PartRemoved =
            BusEvent.define("message.part.removed", MessageSchema.PartRemovedEventPayload.class);

    public static class InfoEventPayload {
        public MessageInfo info;
    }

    public static class RemovedEventPayload {
        public String sessionID;
        public String messageID;

        public RemovedEventPayload() {
        }

        public RemovedEventPayload(String sessionID) {
            this.sessionID = sessionID;
        }

        public String getSessionID() {
            return this.sessionID;
        }

        public void setSessionID(String sessionID) {
            this.sessionID = sessionID;
        }

        public String getMessageID() {
            return this.messageID;
        }

        public void setMessageID(String messageID) {
            this.messageID = messageID;
        }
    }

    public static class PartUpdatedEventPayload {
        public MessagePart part;
        public String delta;
    }

    public static class PartRemovedEventPayload {
        public String sessionID;
        public String messageID;
        public String partID;

        public PartRemovedEventPayload() {
        }

        public PartRemovedEventPayload(String sessionID) {
            this.sessionID = sessionID;
        }

        public String getSessionID() {
            return this.sessionID;
        }

        public void setSessionID(String sessionID) {
            this.sessionID = sessionID;
        }

        public String getMessageID() {
            return this.messageID;
        }

        public void setMessageID(String messageID) {
            this.messageID = messageID;
        }

        public String getPartID() {
            return this.partID;
        }

        public void setPartID(String partID) {
            this.partID = partID;
        }
    }
}
