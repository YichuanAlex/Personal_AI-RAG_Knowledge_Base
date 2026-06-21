package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.asset.group.GroupInfo;

import java.util.List;

/** L1 显式用户路由：slash / direct+seatIds → 对应路径，否则 host NEUTRAL。 */
public final class GroupUserRoutingResolver {

    private GroupUserRoutingResolver() {}

    public static GroupUserRoutingDecision resolve(
            GroupInfo group,
            String text,
            GroupRouting explicit,
            String sessionId) {
        if (group == null) {
            return new GroupUserRoutingDecision(
                    GroupRouting.Mode.host, UtteranceKind.NEUTRAL, List.of(), null, false);
        }
        String coordinator = group.getCoordinatorAgent();
        GroupRouting routing = explicit != null ? explicit : GroupRouting.empty();

        if ("discuss".equalsIgnoreCase(routing.getSlashCommand())
                || routing.getUtteranceKind() == UtteranceKind.OPEN_TOPIC
                        && routing.getMode() == GroupRouting.Mode.host) {
            return new GroupUserRoutingDecision(
                    GroupRouting.Mode.host, UtteranceKind.OPEN_TOPIC, List.of(), coordinator, true);
        }

        if ("continue".equalsIgnoreCase(routing.getSlashCommand())
                || routing.getUtteranceKind() == UtteranceKind.CONTINUE
                        && routing.getMode() == GroupRouting.Mode.host) {
            return new GroupUserRoutingDecision(
                    GroupRouting.Mode.host, UtteranceKind.CONTINUE, List.of(), coordinator, true);
        }

        if ("close".equalsIgnoreCase(routing.getSlashCommand())
                || routing.getUtteranceKind() == UtteranceKind.CLOSE_REQUEST) {
            return new GroupUserRoutingDecision(
                    GroupRouting.Mode.host, UtteranceKind.CLOSE_REQUEST, List.of(), coordinator, true);
        }

        if (routing.getMode() == GroupRouting.Mode.direct && !routing.getSeatIds().isEmpty()) {
            UtteranceKind kind = DirectUtteranceClassifier.infer(text, routing);
            List<String> seats = normalizeSeatIds(group, routing.getSeatIds());
            if (!seats.isEmpty()) {
                return new GroupUserRoutingDecision(
                        GroupRouting.Mode.direct, kind, seats, coordinator, true);
            }
        }

        return new GroupUserRoutingDecision(
                GroupRouting.Mode.host, UtteranceKind.NEUTRAL, List.of(), coordinator, false);
    }

    private static List<String> normalizeSeatIds(GroupInfo group, List<String> seatIds) {
        java.util.LinkedHashSet<String> ordered = new java.util.LinkedHashSet<>();
        for (String id : seatIds) {
            if (id == null || id.isBlank()) continue;
            String trimmed = id.trim();
            if (group.findMember(trimmed) != null) {
                ordered.add(trimmed);
            }
        }
        return List.copyOf(ordered);
    }
}
