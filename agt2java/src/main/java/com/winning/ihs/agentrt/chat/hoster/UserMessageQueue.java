package com.winning.ihs.agentrt.chat.hoster;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.chat.group.GroupRouting;
import com.winning.ihs.agentrt.chat.group.GroupSseHelper;
import com.winning.ihs.agentrt.chat.group.GroupUserRoutingDecision;
import com.winning.ihs.agentrt.chat.state.SseEventEmitter;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.core.project.Storage;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MessageCreate;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 群组会商用户消息队列 — 用户插话入队，主持动作前整批 flush 进主会话（v0.6 P2 携带 groupRouting）。
 */
public final class UserMessageQueue {

    private static final Logger log = LoggerFactory.getLogger(UserMessageQueue.class);

    public record Item(String id, String text, long createdAt, boolean flushed, Map<String, Object> groupRouting) {}

    private UserMessageQueue() {}

    @SuppressWarnings("unchecked")
    public static List<Item> list(String sessionId) {
        return listPending(sessionId);
    }

    @SuppressWarnings("unchecked")
    public static List<Item> listPending(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return List.of();
        try {
            Map<String, Object> raw = Storage.read(storageKey(sessionId), Map.class);
            Object items = raw != null ? raw.get("items") : null;
            if (!(items instanceof List<?> list)) return List.of();
            List<Item> out = new ArrayList<>();
            for (Object o : list) {
                if (o instanceof Map<?, ?> m) {
                    Item item = rowToItem(m);
                    if (item != null && !item.flushed()) {
                        out.add(item);
                    }
                }
            }
            return out;
        } catch (Exception e) {
            return List.of();
        }
    }

    public static int depth(String sessionId) {
        return listPending(sessionId).size();
    }

    public static Item enqueue(String sessionId, String text) {
        return enqueue(sessionId, text, null);
    }

    public static Item enqueue(String sessionId, String text, GroupRouting groupRouting) {
        if (sessionId == null || sessionId.isBlank() || text == null || text.isBlank()) {
            return null;
        }
        String trimmed = text.trim();
        Map<String, Object> routingMap = groupRouting != null && groupRouting.isExplicit()
                ? groupRouting.toUserPartMetadata()
                : null;
        Item item = new Item("uq_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12),
                trimmed, System.currentTimeMillis(), false, routingMap);
        List<Map<String, Object>> items = loadAllItems(sessionId);
        items.add(itemToRow(item));
        persist(sessionId, items);
        broadcastQueue(sessionId);
        log.info("UserMessageQueue enqueue session={} id={} bytes={} routing={}",
                sessionId, item.id(), trimmed.length(), routingMap != null);
        return item;
    }

    /**
     * 主持动作前 flush（legacy）：仅写 user 气泡，不 resolve 路由。
     *
     * @deprecated 使用 {@link UserMessageQueueFlusher#flush}
     */
    @Deprecated
    public static List<String> flush(String sessionId, String agent, String modelId, String directory) {
        if (sessionId == null || sessionId.isBlank()) return List.of();
        List<Item> pending = listPending(sessionId);
        List<String> flushedTexts = new ArrayList<>();
        for (Item item : pending) {
            writeUserBubble(sessionId, item.text(), agent, modelId, directory, null, null);
            flushedTexts.add(item.text());
        }
        markFlushed(sessionId, pending.stream().map(Item::id).toList());
        return flushedTexts;
    }

    public static void markFlushed(String sessionId, List<String> itemIds) {
        if (sessionId == null || sessionId.isBlank() || itemIds == null || itemIds.isEmpty()) return;
        List<Map<String, Object>> items = loadAllItems(sessionId);
        boolean changed = false;
        for (Map<String, Object> row : items) {
            String id = str(row.get("id"));
            if (id != null && itemIds.contains(id)) {
                row.put("flushed", true);
                changed = true;
            }
        }
        if (changed) {
            items.removeIf(row -> Boolean.TRUE.equals(row.get("flushed")));
            persist(sessionId, items);
            broadcastQueue(sessionId);
        }
    }

    public static void writeUserBubble(
            String sessionId,
            String text,
            String agent,
            String modelId,
            String directory,
            GroupRouting routingMeta,
            GroupUserRoutingDecision decision) {
        String effectiveModel = modelId != null && !modelId.isBlank() ? modelId : "glm-5.1";
        String effectiveDir = directory != null ? directory : "";
        ChatMessage msg = MessageCreate.createUserMessage(sessionId, text);
        msg.getInfo().setAgent(agent);
        msg.getInfo().setModel(effectiveModel);
        msg.getInfo().setDirectory(effectiveDir);
        Map<String, Object> meta = buildBubbleMetadata(routingMeta, decision);
        if (msg.getParts() != null) {
            for (MessagePart part : msg.getParts()) {
                if (part != null && part.getType() == MsgPartType.TEXT) {
                    part.setMetadata(meta);
                }
            }
        }
        MessageService.INSTANCE.addMessage(sessionId, msg);
        SseEventEmitter emitter = new SseEventEmitter(sessionId, GlobalBus.INSTANCE);
        emitter.emitMessageUpdated(msg.getInfo());
        for (MessagePart part : msg.getParts()) {
            if (part != null) emitter.emitPartUpdated(part, null);
        }
    }

    private static Map<String, Object> buildBubbleMetadata(
            GroupRouting routingMeta, GroupUserRoutingDecision decision) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("kind", "group.user_queue");
        meta.put("flushed", true);
        if (routingMeta != null && routingMeta.isExplicit()) {
            meta.putAll(routingMeta.toUserPartMetadata());
            meta.put("kind", "group.user_routing");
        } else if (decision != null) {
            meta.put("kind", "group.user_routing");
            meta.put("mode", decision.mode().name());
            meta.put("utteranceKind", decision.utteranceKind().name());
            meta.put("resolvedBy", "flush");
            if (!decision.seatIds().isEmpty()) {
                meta.put("seatIds", decision.seatIds());
            }
        }
        return meta;
    }

    public static void clear(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        try {
            Storage.remove(storageKey(sessionId));
        } catch (Exception ignored) {
        }
        broadcastQueue(sessionId);
    }

    private static Item rowToItem(Map<?, ?> m) {
        String id = str(m.get("id"));
        String text = str(m.get("text"));
        long createdAt = num(m.get("createdAt"));
        boolean flushed = Boolean.TRUE.equals(m.get("flushed"));
        if (id == null || text == null || text.isBlank()) return null;
        Map<String, Object> routing = null;
        Object rawRouting = m.get("groupRouting");
        if (rawRouting instanceof Map<?, ?> rm) {
            Map<String, Object> parsed = new LinkedHashMap<>();
            rm.forEach((k, v) -> parsed.put(String.valueOf(k), v));
            routing = parsed;
        }
        return new Item(id, text, createdAt, flushed, routing);
    }

    private static Map<String, Object> itemToRow(Item item) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", item.id());
        row.put("text", item.text());
        row.put("createdAt", item.createdAt());
        row.put("flushed", false);
        if (item.groupRouting() != null && !item.groupRouting().isEmpty()) {
            row.put("groupRouting", item.groupRouting());
        }
        return row;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> loadAllItems(String sessionId) {
        try {
            Map<String, Object> raw = Storage.read(storageKey(sessionId), Map.class);
            Object items = raw != null ? raw.get("items") : null;
            if (items instanceof List<?> list) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Object o : list) {
                    if (o instanceof Map<?, ?> m) {
                        Map<String, Object> copy = new LinkedHashMap<>();
                        m.forEach((k, v) -> copy.put(String.valueOf(k), v));
                        out.add(copy);
                    }
                }
                return out;
            }
        } catch (Exception ignored) {
        }
        return new ArrayList<>();
    }

    private static void persist(String sessionId, List<Map<String, Object>> items) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sessionId", sessionId);
        payload.put("items", items);
        Storage.write(storageKey(sessionId), payload);
    }

    private static String[] storageKey(String sessionId) {
        return new String[]{"group_user_queue", sessionId};
    }

    private static void broadcastQueue(String sessionId) {
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("sessionId", sessionId);
        event.put("depth", depth(sessionId));
        GroupSseHelper.broadcast("group.user_queue", event);
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private static long num(Object o) {
        if (o instanceof Number n) return n.longValue();
        try {
            return o != null ? Long.parseLong(String.valueOf(o)) : 0L;
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}
