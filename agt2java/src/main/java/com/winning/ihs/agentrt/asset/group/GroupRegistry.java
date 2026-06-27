package com.winning.ihs.agentrt.asset.group;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.asset.space.DgSpacePaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 群组注册中心 — 扫描 {@code dgspace/groups/*}，优先 {@code .agent/group.md}，兼容根目录 {@code group.yaml}。
 *
 * <p>启动轻、使用动：首次访问时惰性扫描；{@link #reload()} 可强制重扫。
 */
public final class GroupRegistry {

    private static final Logger log = LoggerFactory.getLogger(GroupRegistry.class);

    private static final Map<String, GroupInfo> cache = new ConcurrentHashMap<>();
    private static volatile boolean scanned = false;

    private GroupRegistry() {}

    public static GroupInfo get(String groupId) {
        if (groupId == null || groupId.isBlank()) return null;
        ensureScanned();
        return cache.get(groupId);
    }

    public static List<GroupInfo> list() {
        ensureScanned();
        return List.copyOf(cache.values());
    }

    /** 按总管 agent 名反查群组（LLM 常误把 coordinator 当作 groupId）。 */
    public static GroupInfo findByCoordinatorAgent(String agentName) {
        if (agentName == null || agentName.isBlank()) return null;
        ensureScanned();
        for (GroupInfo g : cache.values()) {
            if (agentName.equals(g.getCoordinatorAgent())) return g;
        }
        return null;
    }

    public static void reload() {
        synchronized (GroupRegistry.class) {
            // 先置 scanned=false 再 clear，避免并发读看到 "scanned=true 但 cache 空" 的窗口；
            // 全程持锁，ensureScanned 的双重检查锁在 reload 期间会阻塞并发读直至重扫完成。
            scanned = false;
            cache.clear();
            scanAll();
            scanned = true;
        }
    }

    private static void ensureScanned() {
        if (scanned) return;
        synchronized (GroupRegistry.class) {
            if (scanned) return;
            scanAll();
            scanned = true;
        }
    }

    private static void scanAll() {
        Path groupsRoot = DgSpacePaths.groupsRepo(AgentRTProp.INSTANCE);
        if (!Files.isDirectory(groupsRoot)) {
            log.info("Group repo not present: {}", groupsRoot);
            return;
        }
        try (var stream = Files.list(groupsRoot)) {
            for (Path dir : stream.filter(Files::isDirectory).toList()) {
                String groupId = dir.getFileName().toString();
                if (DgSpacePaths.isHiddenOrSharedDir(groupId)) continue;
                try {
                    GroupInfo info = loadGroupDir(groupId, dir);
                    if (info != null) {
                        cache.put(info.getId(), info);
                        log.info("Registered group {} ({} members, bundle={})",
                                info.getId(), info.getMembers().size(),
                                info.getBundleRoot() != null ? "v2" : "legacy");
                    }
                } catch (Exception e) {
                    log.warn("Failed to parse group {}: {}", dir, e.getMessage());
                }
            }
        } catch (IOException e) {
            log.warn("Failed to scan groups repo {}: {}", groupsRoot, e.getMessage());
        }
    }

    static GroupInfo loadGroupDir(String groupId, Path groupDir) throws IOException {
        Path bundleFile = DgSpacePaths.groupBundleFile(groupDir);
        if (Files.isRegularFile(bundleFile)) {
            return GroupBundleLoader.load(groupId, groupDir);
        }
        Path legacyFile = DgSpacePaths.groupLegacyConfigFile(groupDir);
        if (Files.isRegularFile(legacyFile)) {
            return parse(groupId, groupDir, Files.readString(legacyFile));
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    static GroupInfo parse(String groupId, Path groupDir, String yamlContent) {
        Yaml yaml = new Yaml();
        Map<String, Object> root = yaml.load(yamlContent);
        GroupInfo info = new GroupInfo();
        if (root == null) root = Map.of();

        info.setId(str(root.get("id"), groupId));
        info.setDisplayName(str(root.get("display_name"), groupId));
        info.setDescription(str(root.get("description"), null));

        if (root.get("coordinator") instanceof Map<?, ?> coord) {
            info.setCoordinatorAgent(str(((Map<String, Object>) coord).get("agent"), null));
        }

        if (root.get("goal") instanceof Map<?, ?> goalMap) {
            Map<String, Object> g = (Map<String, Object>) goalMap;
            GroupInfo.GoalPolicy goal = new GroupInfo.GoalPolicy();
            goal.setMode(str(g.get("mode"), goal.getMode()));
            goal.setMaxRounds(intVal(g.get("max_rounds"), goal.getMaxRounds()));
            info.setGoal(goal);
        }

        info.setMembers(parseMembers(root.get("members")));
        info.setDispatch(parseDispatch(root.get("dispatch")));
        info.setDiscussion(parseDiscussion(root.get("discussion")));
        info.setDecision(parseDecision(root.get("decision")));

        info.setWorkspaceRoot(groupDir.toAbsolutePath().normalize().toString());
        Path roster = groupDir.resolve("roster.md");
        if (Files.isRegularFile(roster)) {
            try {
                info.setRosterMarkdown(Files.readString(roster));
            } catch (IOException ignored) {
            }
        }
        return info;
    }

    @SuppressWarnings("unchecked")
    static GroupMember parseMemberInline(Map<String, Object> map) {
        GroupMember member = new GroupMember();
        GroupSeatRef ref = new GroupSeatRef();
        String kind = str(map.get("kind"), "agent");
        if ("avatar".equalsIgnoreCase(kind)) {
            ref.setKind(GroupSeatRef.Kind.AVATAR);
            ref.setUserCode(str(map.get("user_code"), null));
            ref.setAvatarId(str(map.get("avatar_id"), null));
        } else {
            ref.setKind(GroupSeatRef.Kind.AGENT);
            String memberId = str(map.get("id"), null);
            // legacy group.yaml：kind=agent 时常用 id 表示 agents 仓名，缺省 agent 字段
            ref.setAgent(str(map.get("agent"), memberId));
        }
        member.setRef(ref);
        member.setId(str(map.get("id"), null));
        member.setRole(str(map.get("role"), null));
        member.setSkillFocus(strList(map.get("skill_focus")));
        member.setCapabilities(strList(map.get("capabilities")));
        member.setToolsHint(strList(map.get("tools_hint")));
        if (map.get("hidden") instanceof Boolean b) {
            member.setHidden(b);
        }
        if (member.getId() == null && ref.isAvatar()) {
            member.setId("avatar:" + ref.getUserCode() + "/" + ref.getAvatarId());
        }
        return member;
    }

    @SuppressWarnings("unchecked")
    static List<GroupMember> parseMembers(Object raw) {
        if (!(raw instanceof List<?> list)) return List.of();
        List<GroupMember> members = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> m)) continue;
            members.add(parseMemberInline((Map<String, Object>) m));
        }
        return List.copyOf(members);
    }

    @SuppressWarnings("unchecked")
    public static GroupInfo.DispatchPolicy parseDispatch(Object raw) {
        GroupInfo.DispatchPolicy dispatch = new GroupInfo.DispatchPolicy();
        if (!(raw instanceof Map<?, ?> m)) return dispatch;
        Map<String, Object> map = (Map<String, Object>) m;
        dispatch.setStrategy(str(map.get("strategy"), dispatch.getStrategy()));
        if (map.get("auto_assign") instanceof Boolean b) dispatch.setAutoAssign(b);
        dispatch.setMaxParallel(intVal(map.get("max_parallel"), dispatch.getMaxParallel()));
        dispatch.setDefaultTimeoutMs(longVal(map.get("default_timeout_ms"), dispatch.getDefaultTimeoutMs()));
        if (map.get("routes") instanceof List<?> routes) {
            List<GroupInfo.Route> parsed = new ArrayList<>();
            for (Object r : routes) {
                if (!(r instanceof Map<?, ?> rm)) continue;
                Map<String, Object> route = (Map<String, Object>) rm;
                GroupInfo.Route route1 = new GroupInfo.Route();
                route1.setWhen(str(route.get("when"), str(route.get("match"), null)));
                route1.setAssign(str(route.get("assign"), str(route.get("seat"), null)));
                if (route1.getWhen() != null && route1.getAssign() != null) parsed.add(route1);
            }
            dispatch.setRoutes(List.copyOf(parsed));
        }
        return dispatch;
    }

    @SuppressWarnings("unchecked")
    public static GroupInfo.DiscussionPolicy parseDiscussion(Object raw) {
        GroupInfo.DiscussionPolicy discussion = new GroupInfo.DiscussionPolicy();
        if (!(raw instanceof Map<?, ?> m)) return discussion;
        Map<String, Object> map = (Map<String, Object>) m;
        if (map.get("enabled") instanceof Boolean b) discussion.setEnabled(b);

        if (map.get("turn_taking") instanceof Map<?, ?> tt) {
            Map<String, Object> t = (Map<String, Object>) tt;
            GroupInfo.TurnTaking turn = discussion.getTurnTaking();
            turn.setMode(str(t.get("mode"), turn.getMode()));
            turn.setIntraRound(str(t.get("intra_round"), turn.getIntraRound()));
            if (t.get("allow_mention_jump") instanceof Boolean b) turn.setAllowMentionJump(b);
            if (t.get("allow_user_interrupt") instanceof Boolean b) turn.setAllowUserInterrupt(b);
            turn.setDefaultOrder(str(t.get("default_order"), turn.getDefaultOrder()));
            turn.setMaxSpeakersPerRound(intVal(t.get("max_speakers_per_round"), turn.getMaxSpeakersPerRound()));
        }
        if (map.get("convergence") instanceof Map<?, ?> cv) {
            Map<String, Object> c = (Map<String, Object>) cv;
            GroupInfo.Convergence conv = discussion.getConvergence();
            conv.setMode(str(c.get("mode"), conv.getMode()));
            conv.setMaxRounds(intVal(c.get("max_rounds"), conv.getMaxRounds()));
            conv.setMaxDurationMs(longVal(c.get("max_duration_ms"), conv.getMaxDurationMs()));
            conv.setQuietRounds(intVal(c.get("quiet_rounds"), conv.getQuietRounds()));
            if (c.get("require_no_objection") instanceof Boolean b) conv.setRequireNoObjection(b);
        }
        return discussion;
    }

    @SuppressWarnings("unchecked")
    public static GroupInfo.DecisionPolicy parseDecision(Object raw) {
        if (!(raw instanceof Map<?, ?> m)) return null;
        Map<String, Object> map = (Map<String, Object>) m;
        GroupInfo.DecisionPolicy decision = new GroupInfo.DecisionPolicy();
        decision.setPriority(strList(map.get("priority")));
        decision.setVetoSeats(strList(map.get("veto_seats")));
        decision.setDisclaimer(str(map.get("disclaimer"), null));
        return decision;
    }

    // ── helpers ──
    static String str(Object v, String def) {
        if (v instanceof String s && !s.isBlank()) return s.trim();
        if (v != null && !(v instanceof Map) && !(v instanceof List)) return v.toString();
        return def;
    }

    private static int intVal(Object v, int def) {
        if (v instanceof Number n) return n.intValue();
        return def;
    }

    private static long longVal(Object v, long def) {
        if (v instanceof Number n) return n.longValue();
        return def;
    }

    @SuppressWarnings("unchecked")
    private static List<String> strList(Object v) {
        if (!(v instanceof List<?> list)) return List.of();
        List<String> result = new ArrayList<>();
        for (Object o : list) {
            if (o != null) result.add(o.toString());
        }
        return List.copyOf(result);
    }
}
