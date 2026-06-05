package com.winning.ihs.agentrt.tools.cli;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.yaml.snakeyaml.Yaml;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 解析 tool.yaml（agentrt.tool/v1）及 agentcc 遗留格式。 */
public final class CliToolManifestParser {

    static final String API_V1 = "agentrt.tool/v1";

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Yaml YAML = new Yaml();

    private CliToolManifestParser() {}

    @SuppressWarnings("unchecked")
    static List<CliToolEntry> parseFile(Path manifestFile, String sourceId, int priority) {
        if (manifestFile == null || !manifestFile.toFile().isFile()) {
            return List.of();
        }
        Map<String, Object> doc;
        try {
            Object raw = YAML.load(Files.readString(manifestFile));
            if (!(raw instanceof Map<?, ?> map)) {
                return List.of();
            }
            doc = (Map<String, Object>) map;
        } catch (Exception e) {
            return List.of();
        }
        String apiVersion = stringVal(doc.get("apiVersion"));
        String kind = stringVal(doc.get("kind"));
        Path packageDir = manifestFile.getParent();

        if (API_V1.equals(apiVersion) && "cli-package".equals(kind)) {
            return parseCliPackageV1(doc, packageDir, sourceId, priority);
        }
        if (API_V1.equals(apiVersion) && "tool".equals(kind)) {
            CliToolEntry one = parseSingleToolV1(doc, packageDir, sourceId, priority);
            return one != null ? List.of(one) : List.of();
        }
        return parseLegacyAgentcc(doc, packageDir, sourceId, priority);
    }

    @SuppressWarnings("unchecked")
    private static List<CliToolEntry> parseCliPackageV1(Map<String, Object> doc, Path packageDir,
                                                        String sourceId, int priority) {
        String packageCode = stringVal(doc.get("package"));
        if (packageCode.isBlank()) {
            return List.of();
        }
        if ("disabled".equalsIgnoreCase(stringVal(doc.get("status")))) {
            return List.of();
        }
        long timeoutMs = longVal(doc.get("timeoutMs"), 120_000L);
        Map<String, Object> cli = mapVal(doc.get("cli"));
        String entryPoint = stringVal(cli.get("entryPoint"));
        List<String> runTemplate = stringList(cli.get("runTemplate"));
        if (runTemplate.isEmpty()) {
            Map<String, Object> commands = mapVal(cli.get("commands"));
            Object run = commands.get("run");
            if (run instanceof List<?> list) {
                runTemplate = list.stream().map(String::valueOf).toList();
            }
        }
        if (runTemplate.isEmpty()) {
            runTemplate = List.of("run", "{code}", "--json", "{args}", "--json-output");
        }
        Map<String, Object> expose = mapVal(doc.get("expose"));
        String prefix = stringVal(expose.get("prefix"));

        List<CliToolEntry> entries = new ArrayList<>();
        Object toolsObj = doc.get("tools");
        if (!(toolsObj instanceof List<?> tools)) {
            return List.of();
        }
        for (Object item : tools) {
            if (!(item instanceof Map<?, ?> toolMap)) {
                continue;
            }
            Map<String, Object> tool = (Map<String, Object>) toolMap;
            String code = stringVal(tool.get("code"));
            if (code.isBlank()) {
                continue;
            }
            String exposeAs = stringVal(tool.get("expose_as"));
            if (exposeAs.isBlank()) {
                exposeAs = prefix + code;
            }
            entries.add(new CliToolEntry(
                    exposeAs,
                    packageCode,
                    code,
                    stringVal(tool.get("display_name")),
                    stringVal(tool.get("description")),
                    stringVal(tool.get("permission"), "R"),
                    toJsonSchema(tool.get("input_schema")),
                    packageDir,
                    entryPoint,
                    runTemplate,
                    CliToolRuntimeKind.CLI_SUBCOMMAND,
                    null,
                    timeoutMs,
                    sourceId,
                    priority));
        }
        return entries;
    }

    @SuppressWarnings("unchecked")
    private static CliToolEntry parseSingleToolV1(Map<String, Object> doc, Path packageDir,
                                                 String sourceId, int priority) {
        if ("disabled".equalsIgnoreCase(stringVal(doc.get("status")))) {
            return null;
        }
        String toolCode = stringVal(doc.get("tool_code"));
        String exposeAs = stringVal(doc.get("expose_as"));
        if (exposeAs.isBlank()) {
            exposeAs = toolCode;
        }
        if (exposeAs.isBlank()) {
            return null;
        }
        long timeoutMs = longVal(doc.get("timeoutMs"), 30_000L);
        Map<String, Object> runtime = mapVal(doc.get("runtime"));
        String runtimeType = stringVal(runtime.get("type"));
        CliToolRuntimeKind kind = mapRuntimeType(runtimeType);
        String script = stringVal(runtime.get("script"));
        if (script.isBlank()) {
            script = stringVal(mapVal(doc.get("config")).get("scriptPath"));
        }
        return new CliToolEntry(
                exposeAs,
                packageDir.getFileName() != null ? packageDir.getFileName().toString() : toolCode,
                toolCode,
                stringVal(doc.get("display_name")),
                stringVal(doc.get("description")),
                stringVal(doc.get("permission"), "R"),
                toJsonSchema(doc.get("input_schema")),
                packageDir,
                null,
                List.of(),
                kind,
                script,
                timeoutMs,
                sourceId,
                priority);
    }

    @SuppressWarnings("unchecked")
    private static List<CliToolEntry> parseLegacyAgentcc(Map<String, Object> doc, Path packageDir,
                                                         String sourceId, int priority) {
        String kind = stringVal(doc.get("kind"));
        if (!"tool".equals(kind)) {
            return List.of();
        }
        CliToolEntry entry = parseSingleToolV1(legacyToV1(doc), packageDir, sourceId, priority);
        if (entry == null) {
            entry = parseLegacyScriptOnly(doc, packageDir, sourceId, priority);
        }
        return entry != null ? List.of(entry) : List.of();
    }

    @SuppressWarnings("unchecked")
    private static CliToolEntry parseLegacyScriptOnly(Map<String, Object> doc, Path packageDir,
                                                      String sourceId, int priority) {
        String toolCode = stringVal(doc.get("tool_code"));
        if (toolCode.isBlank()) {
            return null;
        }
        Map<String, Object> config = mapVal(doc.get("config"));
        String script = stringVal(config.get("scriptPath"));
        CliToolRuntimeKind kind = mapLegacyRuntimeEnv(config.get("runtimeEnv"), script);
        return new CliToolEntry(
                toolCode,
                packageDir.getFileName() != null ? packageDir.getFileName().toString() : toolCode,
                toolCode,
                stringVal(doc.get("tool_name")),
                stringVal(doc.get("tool_desc")),
                stringVal(config.get("permission"), "R"),
                toJsonSchema(doc.get("input_schema")),
                packageDir,
                null,
                List.of(),
                kind,
                script,
                longVal(config.get("timeout"), 30_000L),
                sourceId,
                priority);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> legacyToV1(Map<String, Object> doc) {
        Map<String, Object> v1 = new LinkedHashMap<>(doc);
        Map<String, Object> config = mapVal(doc.get("config"));
        if (!v1.containsKey("display_name") && doc.get("tool_name") != null) {
            v1.put("display_name", doc.get("tool_name"));
        }
        if (!v1.containsKey("description") && doc.get("tool_desc") != null) {
            v1.put("description", doc.get("tool_desc"));
        }
        if (!v1.containsKey("runtime") && !config.isEmpty()) {
            Map<String, Object> runtime = new LinkedHashMap<>();
            runtime.put("type", runtimeKindToType(
                    mapLegacyRuntimeEnv(config.get("runtimeEnv"), stringVal(config.get("scriptPath")))));
            runtime.put("script", config.get("scriptPath"));
            v1.put("runtime", runtime);
        }
        if (!v1.containsKey("permission")) {
            v1.put("permission", config.get("permission"));
        }
        if (!v1.containsKey("timeoutMs") && config.get("timeout") != null) {
            v1.put("timeoutMs", config.get("timeout"));
        }
        return v1;
    }

    static String runtimeKindToType(CliToolRuntimeKind kind) {
        return switch (kind) {
            case CLI_SUBCOMMAND -> "cli-subcommand";
            case PYTHON_SCRIPT -> "python-script";
            case SHELL_SCRIPT -> "shell-script";
            case NODE_SCRIPT -> "node-script";
        };
    }

    static CliToolRuntimeKind mapRuntimeType(String type) {
        if (type == null || type.isBlank()) {
            return CliToolRuntimeKind.NODE_SCRIPT;
        }
        return switch (type.toLowerCase()) {
            case "cli", "cli-subcommand" -> CliToolRuntimeKind.CLI_SUBCOMMAND;
            case "python-script", "python" -> CliToolRuntimeKind.PYTHON_SCRIPT;
            case "shell-script", "shell", "sh" -> CliToolRuntimeKind.SHELL_SCRIPT;
            default -> CliToolRuntimeKind.NODE_SCRIPT;
        };
    }

    static CliToolRuntimeKind mapLegacyRuntimeEnv(Object runtimeEnv, String scriptPath) {
        String lower = scriptPath == null ? "" : scriptPath.toLowerCase();
        if (lower.endsWith(".py")) {
            return CliToolRuntimeKind.PYTHON_SCRIPT;
        }
        if (lower.endsWith(".sh")) {
            return CliToolRuntimeKind.SHELL_SCRIPT;
        }
        if (lower.endsWith(".js")) {
            return CliToolRuntimeKind.NODE_SCRIPT;
        }
        if (runtimeEnv instanceof Number n) {
            return switch (n.intValue()) {
                case 2 -> CliToolRuntimeKind.PYTHON_SCRIPT;
                case 3 -> CliToolRuntimeKind.SHELL_SCRIPT;
                default -> CliToolRuntimeKind.NODE_SCRIPT;
            };
        }
        return CliToolRuntimeKind.NODE_SCRIPT;
    }

    private static String toJsonSchema(Object schema) {
        if (schema == null) {
            return "{\"type\":\"object\",\"properties\":{}}";
        }
        try {
            return JSON.writeValueAsString(schema);
        } catch (Exception e) {
            return "{\"type\":\"object\",\"properties\":{}}";
        }
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> mapVal(Object o) {
        if (o instanceof Map<?, ?> m) {
            return (Map<String, Object>) m;
        }
        return Map.of();
    }

    static String stringVal(Object o) {
        return stringVal(o, "");
    }

    static String stringVal(Object o, String defaultVal) {
        if (o == null) {
            return defaultVal;
        }
        String s = String.valueOf(o).trim();
        return s.isEmpty() ? defaultVal : s;
    }

    static long longVal(Object o, long defaultVal) {
        if (o instanceof Number n) {
            return n.longValue();
        }
        return defaultVal;
    }

    static List<String> stringList(Object o) {
        if (!(o instanceof List<?> list)) {
            return List.of();
        }
        return list.stream().map(String::valueOf).toList();
    }
}
