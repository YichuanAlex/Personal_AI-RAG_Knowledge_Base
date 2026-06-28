package com.winning.ihs.agentrt.tools.agent;

import com.winning.ihs.agentrt.asset.space.DgspaceService;
import com.winning.ihs.agentrt.asset.space.SystemWriteScope;
import com.winning.ihs.agentrt.tools.base.AbstractAgentTool;
import com.winning.ihs.agentrt.tools.base.OtherTool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * bundle 资源创建工具基类 — 提供 scope 校验、原子写、reload、结果构造等公共能力。
 *
 * <p>子类按资源类型实现各自的 {@code @Tool} 方法（skill_create / a2ui_create / ...），
 * 路径解析一律经 {@link SystemWriteScope#resolve}，限定在调用方自己 .agent 的资源子目录内。
 */
abstract class CreateToolBase extends AbstractAgentTool {

    static final Logger log = LoggerFactory.getLogger("bundle-asset-create");

    /** resourceId 命名规则：1–64 字符，不含路径分隔符/空白/控制字符。 */
    static final Pattern RESOURCE_ID_PATTERN = Pattern.compile("^[^/\\\\:\\s\\u0000-\\u001F]{1,64}$");

    /** 当前调用方写作用域；无作用域时返回拒绝 Map，通过返回 null。 */
    protected static SystemWriteScope requireScope() {
        return SystemWriteScope.current();
    }

    /** 触发全量热加载。 */
    protected static void reload() {
        try {
            if (DgspaceService.INSTANCE != null) {
                DgspaceService.INSTANCE.reload();
            }
        } catch (Exception e) {
            log.warn("reload after bundle asset create failed: {}", e.getMessage());
        }
    }

    /** 校验 resourceId 合法性，非法返回错误 Map，通过返回 null。 */
    protected static Map<String, Object> validateId(String id) {
        if (id == null || !RESOURCE_ID_PATTERN.matcher(id).matches()) {
            return Map.of("success", false,
                    "error", "id 非法（1–64 字符，不含路径分隔符/空白）: " + id);
        }
        return null;
    }

    /** 无 scope 时的拒绝响应。 */
    protected static Map<String, Object> noScopeError() {
        return Map.of("success", false,
                "error", "当前调用方无 .agent bundle 写作用域（内置管理智能体或未绑定数字空间智能体/分身）");
    }

    /** 构造成功响应。 */
    protected static Map<String, Object> ok(SystemWriteScope scope, String relPath, Path absPath) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("success", true);
        out.put("owner", scope.ownerLabel());
        out.put("path", relPath);
        out.put("absPath", absPath.toString());
        return out;
    }

    /** 构造失败响应。 */
    protected static Map<String, Object> fail(String msg) {
        return Map.of("success", false, "error", msg);
    }

    /** 写字符串文件（UTF-8），自动建父目录。 */
    protected static void writeText(Path file, String content) throws Exception {
        if (file.getParent() != null) {
            Files.createDirectories(file.getParent());
        }
        Files.writeString(file, content == null ? "" : content, StandardCharsets.UTF_8);
    }

    /** 读字符串文件（UTF-8）；不存在返回 null。 */
    protected static String readText(Path file) throws Exception {
        if (!Files.isRegularFile(file)) {
            return null;
        }
        return Files.readString(file, StandardCharsets.UTF_8);
    }

    /** YAML 简单转义：含特殊字符则双引号包裹。 */
    protected static String escYaml(String s) {
        if (s == null) return "\"\"";
        if (s.contains(":") || s.contains("#") || s.contains("\"") || s.startsWith(" ")
                || s.endsWith(" ") || s.contains("\n")) {
            return "\"" + s.replace("\"", "\\\"") + "\"";
        }
        return s;
    }

    /** 在含 anchor（trim 后相等）的行之后插入 chunk（chunk 紧跟该行）。未找到则追加 anchor: 行 + chunk。 */
    protected static String insertAfterLine(String text, String anchor, String chunk) {
        StringBuilder out = new StringBuilder();
        boolean inserted = false;
        for (String line : text.split("\n", -1)) {
            out.append(line).append("\n");
            if (!inserted && line.trim().equals(anchor)) {
                out.append(chunk);
                inserted = true;
            }
        }
        if (!inserted) {
            out.append(anchor).append(":\n").append(chunk);
        }
        return out.toString();
    }

    /** 文本中是否存在 trim 后等于 anchor 的行。 */
    protected static boolean containsLine(String text, String anchor) {
        if (text == null) return false;
        for (String line : text.split("\n", -1)) {
            if (line.trim().equals(anchor)) {
                return true;
            }
        }
        return false;
    }

    protected static String callerName() {
        try {
            return com.winning.ihs.agentrt.tools.base.ContextHolder.getAgentName();
        } catch (Exception ignored) {
            return null;
        }
    }
}
