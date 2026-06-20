package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupMember;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** 纯文本 + routing_hints → 唯一 seat（v0.6）。 */
public final class GroupSeatTextResolver {

    private static final Pattern NAMING_PATTERN = Pattern.compile(
            "(请|让|麻烦|叫|由|先)?(.{0,8}?(?:席|师|总管))?(来说|先看|先讲|验真|分析|回答|讲讲)?",
            Pattern.CASE_INSENSITIVE);

    private GroupSeatTextResolver() {}

    public enum MatchKind { none, unique, ambiguous }

    public record SeatMatch(MatchKind kind, List<String> seatIds) {
        public static SeatMatch none() { return new SeatMatch(MatchKind.none, List.of()); }
        public static SeatMatch unique(String seatId) { return new SeatMatch(MatchKind.unique, List.of(seatId)); }
        public static SeatMatch ambiguous(List<String> ids) { return new SeatMatch(MatchKind.ambiguous, List.copyOf(ids)); }
    }

    public static SeatMatch resolveUnique(GroupInfo group, String text) {
        if (group == null || text == null || text.isBlank()) return SeatMatch.none();
        List<String> hits = findSeatHits(group, text.trim());
        if (hits.isEmpty()) return SeatMatch.none();
        if (hits.size() == 1) return SeatMatch.unique(hits.get(0));
        return SeatMatch.ambiguous(hits);
    }

    public static boolean hasNamingPattern(String text) {
        if (text == null || text.isBlank()) return false;
        String t = text.trim();
        return t.contains("请") || t.contains("让") || t.contains("麻烦")
                || t.contains("来说") || t.contains("先看") || t.contains("先讲")
                || t.contains("你先") || t.contains("你来");
    }

    static List<String> findSeatHits(GroupInfo group, String text) {
        Set<String> hits = new LinkedHashSet<>();
        String lower = text.toLowerCase();

        for (GroupMember m : group.getMembers()) {
            if (matchesMemberText(m, lower, text)) {
                hits.add(m.getId());
            }
        }

        for (GroupInfo.Route route : group.getDispatch().getRoutes()) {
            if (route.getWhen() == null || route.getAssign() == null) continue;
            if (matchesRoutePattern(route.getWhen(), text) && group.findMember(route.getAssign()) != null) {
                hits.add(route.getAssign());
            }
        }
        return new ArrayList<>(hits);
    }

    private static boolean matchesMemberText(GroupMember m, String lower, String original) {
        if (m.getId() != null && (lower.contains(m.getId().toLowerCase()) || original.contains(m.getId()))) {
            return true;
        }
        if (m.getDisplayName() != null && !m.getDisplayName().isBlank() && original.contains(m.getDisplayName())) {
            return true;
        }
        if (m.getRole() != null && !m.getRole().isBlank() && original.contains(m.getRole())) {
            return true;
        }
        for (String cap : m.getCapabilities()) {
            if (cap != null && !cap.isBlank() && original.contains(cap)) {
                return true;
            }
        }
        for (String skill : m.getSkillFocus()) {
            if (skill != null && !skill.isBlank() && original.contains(skill)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesRoutePattern(String whenPattern, String text) {
        if (whenPattern == null || whenPattern.isBlank()) return false;
        String p = whenPattern.trim();
        if (p.startsWith("/") && p.endsWith("/") && p.length() > 2) {
            p = p.substring(1, p.length() - 1);
        }
        try {
            return Pattern.compile(p, Pattern.CASE_INSENSITIVE).matcher(text).find();
        } catch (Exception e) {
            return text.contains(p);
        }
    }
}
