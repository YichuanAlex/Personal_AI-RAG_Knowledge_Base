package com.winning.ihs.agentrt.asset.group;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 加载群组 v2.1 bundle：{@code .agent/group.md} 与 {@code seats/{id}/seat.yaml}。
 */
public final class GroupBundleLoader {

    private static final Logger log = LoggerFactory.getLogger(GroupBundleLoader.class);

    private GroupBundleLoader() {}

    public static GroupInfo load(String groupId, Path groupDir) throws IOException {
        Path agentDir = groupDir.resolve(".agent");
        Path groupMd = agentDir.resolve("group.md");
        if (!Files.isRegularFile(groupMd)) {
            throw new IOException("Missing group bundle: " + groupMd);
        }
        String raw = Files.readString(groupMd);
        GroupParsedFrontmatter fm = GroupFrontmatterParser.parse(raw);

        GroupInfo info = new GroupInfo();
        Map<String, Object> root = fm.data();
        info.setId(str(root.get("id"), groupId));
        info.setDisplayName(str(root.get("display_name"), groupId));
        info.setDescription(str(root.get("description"), null));
        info.setProtocolMarkdown(fm.markdownBody());
        info.setBundleRoot(agentDir.toString());

        if (root.get("coordinator") instanceof Map<?, ?> coord) {
            @SuppressWarnings("unchecked")
            Map<String, Object> c = (Map<String, Object>) coord;
            info.setCoordinatorAgent(str(c.get("agent"), null));
            String seatRel = str(c.get("seat"), null);
            if (seatRel != null) {
                Path seatFile = agentDir.resolve(seatRel);
                GroupMember coordinatorSeat = GroupSeatLoader.load(seatFile);
                if (coordinatorSeat != null) {
                    coordinatorSeat.setCoordinator(true);
                    info.setCoordinatorSeat(coordinatorSeat);
                }
            }
        }

        info.setMembers(loadMembers(agentDir, root.get("members")));
        applyRoutingHints(info, root.get("routing_hints"));
        if (root.get("dispatch") != null) {
            info.setDispatch(GroupRegistry.parseDispatch(root.get("dispatch")));
        }
        info.setDiscussion(GroupRegistry.parseDiscussion(root.get("discussion")));
        info.setDecision(GroupRegistry.parseDecision(root.get("decision")));

        info.setWorkspaceRoot(resolveWorkspaceRoot(groupDir, agentDir, root.get("resources")).toString());

        Path roster = groupDir.resolve("roster.md");
        if (Files.isRegularFile(roster)) {
            info.setRosterMarkdown(Files.readString(roster));
        }
        return info;
    }

    @SuppressWarnings("unchecked")
    private static List<GroupMember> loadMembers(Path agentDir, Object raw) throws IOException {
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<GroupMember> members = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> m)) continue;
            Map<String, Object> map = (Map<String, Object>) m;
            String id = str(map.get("id"), null);
            String seatRel = str(map.get("seat"), null);
            GroupMember member = null;
            if (seatRel != null) {
                member = GroupSeatLoader.load(agentDir.resolve(seatRel));
            }
            if (member == null) {
                member = GroupRegistry.parseMemberInline(map);
            } else if (id != null && !id.isBlank()) {
                member.setId(id);
            }
            if (member != null && member.getId() != null) {
                members.add(member);
            }
        }
        return List.copyOf(members);
    }

    @SuppressWarnings("unchecked")
    private static void applyRoutingHints(GroupInfo info, Object raw) {
        if (!(raw instanceof Map<?, ?> m)) return;
        Map<String, Object> map = (Map<String, Object>) m;
        GroupInfo.DispatchPolicy dispatch = info.getDispatch();
        if (map.get("auto_assign") instanceof Boolean b) {
            dispatch.setAutoAssign(b);
        }
        if (map.get("routes") instanceof List<?> routes) {
            List<GroupInfo.Route> parsed = new ArrayList<>();
            for (Object r : routes) {
                if (!(r instanceof Map<?, ?> rm)) continue;
                Map<String, Object> route = (Map<String, Object>) rm;
                GroupInfo.Route route1 = new GroupInfo.Route();
                route1.setWhen(str(route.get("match"), str(route.get("when"), null)));
                route1.setAssign(str(route.get("seat"), str(route.get("assign"), null)));
                if (route1.getWhen() != null && route1.getAssign() != null) {
                    parsed.add(route1);
                }
            }
            dispatch.setRoutes(List.copyOf(parsed));
        }
    }

    /** 群组工作空间根默认为 {@code groups/{id}/}；{@code resources.workspace} 可显式覆盖（相对 .agent/）。 */
    @SuppressWarnings("unchecked")
    private static Path resolveWorkspaceRoot(Path groupDir, Path agentDir, Object resourcesRaw) {
        Path fallback = groupDir.toAbsolutePath().normalize();
        if (!(resourcesRaw instanceof Map<?, ?> resources)) {
            return fallback;
        }
        Map<String, Object> map = (Map<String, Object>) resources;
        String rel = str(map.get("workspace"), null);
        if (rel == null || rel.isBlank()) {
            return fallback;
        }
        Path resolved = agentDir.resolve(rel).normalize();
        if (Files.isDirectory(resolved)) {
            return resolved.toAbsolutePath().normalize();
        }
        log.debug("Group workspace {} not found, using group root {}", resolved, fallback);
        return fallback;
    }

    private static String str(Object v, String def) {
        if (v instanceof String s && !s.isBlank()) return s.trim();
        if (v != null && !(v instanceof Map) && !(v instanceof List)) return v.toString();
        return def;
    }
}
