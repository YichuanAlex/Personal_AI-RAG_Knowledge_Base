package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.core.project.Storage;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 群组 direct 编排器持久化 — 支持重启后 mid-@ 恢复 */
final class GroupOrchPersistence {

    private GroupOrchPersistence() { }

    static void persist(GroupOrchContext ctx) {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("state", ctx.state.name());
        state.put("groupId", ctx.groupId);
        state.put("seatIds", ctx.runQueue != null ? new ArrayList<>(ctx.runQueue) : List.of());
        state.put("runIndex", ctx.runIndex);
        state.put("userTopic", ctx.userTopic);
        if (ctx.utteranceKind != null) {
            state.put("utteranceKind", ctx.utteranceKind.name());
        }
        state.put("modelId", ctx.modelId);
        state.put("activeSeatId", ctx.activeSeatId);
        state.put("reason", ctx.reason);
        Storage.write(storageKey(ctx.sessionId), state);
    }

    static void restoreIfPresent(GroupOrchContext ctx) {
        if (ctx.sessionId == null || ctx.sessionId.isBlank()) return;
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> state = Storage.read(storageKey(ctx.sessionId), Map.class);
            if (state == null) return;
            synchronized (ctx.advanceLock) {
                ctx.state = parseState(str(state.get("state")));
                ctx.groupId = str(state.get("groupId"));
                ctx.runQueue = parseSeatIds(state.get("seatIds"));
                ctx.runIndex = intVal(state.get("runIndex"), -1);
                ctx.userTopic = str(state.get("userTopic"));
                String kindStr = str(state.get("utteranceKind"));
                if (kindStr != null) {
                    try {
                        ctx.utteranceKind = UtteranceKind.valueOf(kindStr);
                    } catch (IllegalArgumentException ignored) {
                    }
                }
                ctx.modelId = str(state.get("modelId"));
                ctx.activeSeatId = str(state.get("activeSeatId"));
                ctx.reason = str(state.get("reason"));
            }
        } catch (Exception ignored) {
        }
    }

    static void clear(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        Storage.write(storageKey(sessionId), Map.of());
    }

    private static String[] storageKey(String sessionId) {
        return new String[]{"group_direct_orch", sessionId};
    }

    private static GroupOrchState parseState(String s) {
        if (s == null) return GroupOrchState.IDLE;
        try {
            return GroupOrchState.valueOf(s);
        } catch (IllegalArgumentException e) {
            return GroupOrchState.IDLE;
        }
    }

    @SuppressWarnings("unchecked")
    private static List<String> parseSeatIds(Object raw) {
        if (!(raw instanceof List<?> list)) return List.of();
        List<String> seats = new ArrayList<>();
        for (Object o : list) {
            if (o != null && !String.valueOf(o).isBlank()) {
                seats.add(String.valueOf(o).trim());
            }
        }
        return List.copyOf(seats);
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private static int intVal(Object o, int def) {
        if (o instanceof Number n) return n.intValue();
        try {
            return o != null ? Integer.parseInt(String.valueOf(o)) : def;
        } catch (NumberFormatException e) {
            return def;
        }
    }
}
