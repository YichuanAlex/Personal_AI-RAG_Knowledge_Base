package com.winning.ihs.agentrt.asset.group;

import com.winning.ihs.agentrt.asset.policy.AssetPolicyParser;
import com.winning.ihs.agentrt.asset.policy.McpPolicy;
import com.winning.ihs.agentrt.asset.policy.SkillsPolicy;
import com.winning.ihs.agentrt.asset.policy.ToolsPolicy;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 解析 {@code .agent/seats/{id}/seat.yaml} → {@link GroupMember}（ref + overlay）。 */
public final class GroupSeatLoader {

    private GroupSeatLoader() {}

    public static GroupMember load(Path seatFile) throws IOException {
        if (seatFile == null || !Files.isRegularFile(seatFile)) {
            return null;
        }
        return parse(Files.readString(seatFile), seatFile);
    }

    @SuppressWarnings("unchecked")
    static GroupMember parse(String yamlContent, Path seatFile) {
        Yaml yaml = new Yaml();
        Map<String, Object> root = yaml.load(yamlContent);
        if (root == null) {
            return null;
        }

        GroupMember member = new GroupMember();
        String seatId = str(root.get("seat_id"));
        if (seatId == null) {
            seatId = seatFile != null ? seatFile.getParent().getFileName().toString() : null;
        }
        member.setId(seatId);

        GroupSeatRef ref = new GroupSeatRef();
        String kind = str(root.get("kind"));
        if ("avatar".equalsIgnoreCase(kind)) {
            ref.setKind(GroupSeatRef.Kind.AVATAR);
            ref.setUserCode(str(root.get("user_code")));
            ref.setAvatarId(str(root.get("avatar_id")));
            ref.setDoppelPath(str(root.get("doppel")));
        } else {
            ref.setKind(GroupSeatRef.Kind.AGENT);
            ref.setAgent(str(root.get("agent")));
        }
        member.setRef(ref);

        member.setDisplayName(str(root.get("display_name")));
        member.setRole(str(root.get("role")));
        member.setCapabilities(strList(root.get("capabilities")));
        member.setCoordinator(Boolean.TRUE.equals(root.get("is_coordinator")));
        Object hiddenVal = root.get("hidden");
        if (hiddenVal instanceof Boolean b) {
            member.setHidden(b);
        }

        ToolsPolicy tools = AssetPolicyParser.parseTools(root.get("tools"));
        if (tools != null) member.setTools(tools);
        SkillsPolicy skills = AssetPolicyParser.parseSkills(root.get("skills"));
        if (skills != null) {
            member.setSkills(skills);
            if (skills.getAllow() != null && !skills.getAllow().isEmpty()) {
                member.setSkillFocus(skills.getAllow());
            }
        }
        McpPolicy mcp = AssetPolicyParser.parseMcp(root.get("mcp"));
        if (mcp != null) member.setMcp(mcp);

        if (root.get("on_call") instanceof Map<?, ?> onCall) {
            Map<String, String> hints = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : onCall.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    hints.put(String.valueOf(e.getKey()), String.valueOf(e.getValue()));
                }
            }
            member.setOnCall(hints);
        }

        if (member.getId() == null && ref.isAvatar()
                && ref.getUserCode() != null && ref.getAvatarId() != null) {
            member.setId("avatar:" + ref.getUserCode() + "/" + ref.getAvatarId());
        }
        return member;
    }

    private static String str(Object v) {
        if (v instanceof String s && !s.isBlank()) return s.trim();
        if (v != null && !(v instanceof Map) && !(v instanceof List)) return v.toString();
        return null;
    }

    @SuppressWarnings("unchecked")
    private static List<String> strList(Object v) {
        if (!(v instanceof List<?> list)) return List.of();
        return list.stream().map(String::valueOf).toList();
    }
}
