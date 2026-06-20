package com.winning.ihs.agentrt.chat.group;

import java.util.List;

/** {@link GroupUserRoutingResolver} 输出。 */
public record GroupUserRoutingDecision(
        GroupRouting.Mode mode,
        UtteranceKind utteranceKind,
        List<String> seatIds,
        String coordinatorAgent,
        boolean explicitRouting) {

    public boolean isDirect() {
        return mode == GroupRouting.Mode.direct && seatIds != null && !seatIds.isEmpty();
    }

    public boolean isHost() {
        return mode == GroupRouting.Mode.host || !isDirect();
    }
}
