package com.winning.ihs.agentrt.chat.group;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 领域层群路由 — 由 {@link com.winning.ihs.agentrt.base.agtdto.GroupRoutingMapper} 从
 * {@link com.winning.ihs.agentrt.base.agtdto.PromptGroupRouting} 转换，或从 message/队列 metadata
 * 经 {@link #fromMap(Object)} 解析。
 */
public final class GroupRouting {

    public enum Mode { host, direct }

    private Mode mode;
    private List<String> seatIds = List.of();
    private UtteranceKind utteranceKind;
    private String slashCommand;
    private String source;
    private String resolvedBy;

    public static GroupRouting empty() {
        return new GroupRouting();
    }

    @SuppressWarnings("unchecked")
    public static GroupRouting fromMap(Object raw) {
        if (!(raw instanceof Map<?, ?> m)) {
            return empty();
        }
        Map<String, Object> map = (Map<String, Object>) m;
        GroupRouting r = new GroupRouting();
        if (map.get("mode") instanceof String modeStr && !modeStr.isBlank()) {
            try {
                r.mode = Mode.valueOf(modeStr.trim().toLowerCase());
            } catch (IllegalArgumentException ignored) {
            }
        }
        r.seatIds = strList(map.get("seatIds"));
        if (map.get("utteranceKind") instanceof String kindStr && !kindStr.isBlank()) {
            try {
                r.utteranceKind = UtteranceKind.valueOf(kindStr.trim().toUpperCase());
            } catch (IllegalArgumentException ignored) {
            }
        }
        r.slashCommand = str(map.get("slashCommand"));
        r.source = str(map.get("source"));
        r.resolvedBy = str(map.get("resolvedBy"));
        return r;
    }

    public Map<String, Object> toUserPartMetadata() {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("kind", "group.user_routing");
        if (mode != null) meta.put("mode", mode.name());
        if (seatIds != null && !seatIds.isEmpty()) meta.put("seatIds", List.copyOf(seatIds));
        if (utteranceKind != null) meta.put("utteranceKind", utteranceKind.name());
        if (slashCommand != null) meta.put("slashCommand", slashCommand);
        if (source != null) meta.put("source", source);
        if (resolvedBy != null) meta.put("resolvedBy", resolvedBy);
        return meta;
    }

    public boolean isExplicit() {
        return mode != null
                || (slashCommand != null && !slashCommand.isBlank())
                || (seatIds != null && !seatIds.isEmpty())
                || utteranceKind != null;
    }

    public Mode getMode() { return mode; }
    public void setMode(Mode mode) { this.mode = mode; }
    public List<String> getSeatIds() { return seatIds; }
    public void setSeatIds(List<String> seatIds) { this.seatIds = seatIds != null ? seatIds : List.of(); }
    public UtteranceKind getUtteranceKind() { return utteranceKind; }
    public void setUtteranceKind(UtteranceKind utteranceKind) { this.utteranceKind = utteranceKind; }
    public String getSlashCommand() { return slashCommand; }
    public void setSlashCommand(String slashCommand) { this.slashCommand = slashCommand; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public String getResolvedBy() { return resolvedBy; }
    public void setResolvedBy(String resolvedBy) { this.resolvedBy = resolvedBy; }

    private static String str(Object v) {
        if (v instanceof String s && !s.isBlank()) return s.trim();
        return null;
    }

    @SuppressWarnings("unchecked")
    private static List<String> strList(Object raw) {
        if (!(raw instanceof List<?> list) || list.isEmpty()) return List.of();
        List<String> out = new ArrayList<>();
        for (Object o : list) {
            if (o instanceof String s && !s.isBlank()) out.add(s.trim());
        }
        return List.copyOf(out);
    }
}
