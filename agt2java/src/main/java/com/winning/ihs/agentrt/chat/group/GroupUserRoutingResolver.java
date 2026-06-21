package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.asset.group.GroupInfo;

import java.util.List;

/** 三层用户路由：L1 显式 → L2 文本 → L3 host（v0.6）。 */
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

        // L1: slash / discuss
        if ("discuss".equalsIgnoreCase(routing.getSlashCommand())
                || routing.getUtteranceKind() == UtteranceKind.OPEN_TOPIC && routing.getMode() == GroupRouting.Mode.host) {
            return new GroupUserRoutingDecision(
                    GroupRouting.Mode.host, UtteranceKind.OPEN_TOPIC, List.of(), coordinator, true);
        }

        // L1: slash / continue
        if ("continue".equalsIgnoreCase(routing.getSlashCommand())
                || routing.getUtteranceKind() == UtteranceKind.CONTINUE && routing.getMode() == GroupRouting.Mode.host) {
            return new GroupUserRoutingDecision(
                    GroupRouting.Mode.host, UtteranceKind.CONTINUE, List.of(), coordinator, true);
        }

        // L1: slash / close
        if ("close".equalsIgnoreCase(routing.getSlashCommand())
                || routing.getUtteranceKind() == UtteranceKind.CLOSE_REQUEST) {
            return new GroupUserRoutingDecision(
                    GroupRouting.Mode.host, UtteranceKind.CLOSE_REQUEST, List.of(), coordinator, true);
        }

        // L1: explicit direct（支持多席按序接力）
        if (routing.getMode() == GroupRouting.Mode.direct && !routing.getSeatIds().isEmpty()) {
            UtteranceKind kind = routing.getUtteranceKind() != null
                    ? routing.getUtteranceKind()
                    : inferDirectKind(text);
            List<String> seats = normalizeSeatIds(group, routing.getSeatIds());
            if (!seats.isEmpty()) {
                return new GroupUserRoutingDecision(
                        GroupRouting.Mode.direct, kind, seats, coordinator, true);
            }
        }

        String body = text != null ? text.trim() : "";

        // L2: 行首 @ + 唯一席 → direct（优先于 CONTINUE 等 host 兜底；前端未带 groupRouting 时仍叫席）
        if (body.startsWith("@")) {
            GroupSeatTextResolver.SeatMatch atSeat = GroupSeatTextResolver.resolveUnique(group, body);
            if (atSeat.kind() == GroupSeatTextResolver.MatchKind.unique) {
                return new GroupUserRoutingDecision(
                        GroupRouting.Mode.direct,
                        inferDirectKind(body),
                        atSeat.seatIds(),
                        coordinator,
                        false);
            }
        }

        // L2: EXECUTE
        if (GroupUtteranceClassifier.classify(body, sessionId) == UtteranceKind.EXECUTE) {
            return new GroupUserRoutingDecision(
                    GroupRouting.Mode.host, UtteranceKind.EXECUTE, List.of(), coordinator, false);
        }

        UtteranceKind kind = GroupUtteranceClassifier.classify(body, sessionId);

        // L2: OPEN_TOPIC from text
        if (kind == UtteranceKind.OPEN_TOPIC) {
            return new GroupUserRoutingDecision(
                    GroupRouting.Mode.host, UtteranceKind.OPEN_TOPIC, List.of(), coordinator, false);
        }

        // L2: DIRECT_QA / DIRECT_TASK with unique seat + naming rules
        if (kind == UtteranceKind.DIRECT_QA || kind == UtteranceKind.DIRECT_TASK) {
            GroupSeatTextResolver.SeatMatch match = GroupSeatTextResolver.resolveUnique(group, body);
            if (match.kind() == GroupSeatTextResolver.MatchKind.unique) {
                if (kind == UtteranceKind.DIRECT_QA || GroupSeatTextResolver.hasNamingPattern(body)) {
                    return new GroupUserRoutingDecision(
                            GroupRouting.Mode.direct, kind, match.seatIds(), coordinator, false);
                }
            }
        }

        if (kind == UtteranceKind.CONTINUE) {
            return new GroupUserRoutingDecision(
                    GroupRouting.Mode.host, UtteranceKind.CONTINUE, List.of(), coordinator, false);
        }

        // L3: host / NEUTRAL
        return new GroupUserRoutingDecision(
                GroupRouting.Mode.host, UtteranceKind.NEUTRAL, List.of(), coordinator, false);
    }

    private static UtteranceKind inferDirectKind(String text) {
        if (text != null && GroupUtteranceClassifier.classify(text, null) == UtteranceKind.DIRECT_QA) {
            return UtteranceKind.DIRECT_QA;
        }
        return UtteranceKind.DIRECT_TASK;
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
