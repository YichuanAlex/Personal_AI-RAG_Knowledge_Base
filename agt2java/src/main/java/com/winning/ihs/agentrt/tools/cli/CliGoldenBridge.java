package com.winning.ihs.agentrt.tools.cli;

import com.winning.ihs.agentrt.find.engine.SearchDocument;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/** Golden dataset ↔ CliToolEntry 转换 */
public final class CliGoldenBridge {

    private CliGoldenBridge() {}

    public static CliToolEntry toCliToolEntry(SearchDocument doc) {
        MapHolder f = new MapHolder(doc.getFields());
        String id = doc.getId();
        String toolCode = f.get("toolCode", f.get("name", id));
        String packageCode = f.get("package", f.get("packageCode", "default"));
        return new CliToolEntry(
                id,
                packageCode,
                toolCode,
                f.get("displayName", toolCode),
                f.get("description", doc.getText()),
                f.get("permission", "R"),
                f.get("schema", f.get("inputSchemaJson", "")),
                Path.of("."),
                f.get("entryPoint", ""),
                parseCommand(f.get("runCommand", "")),
                CliToolRuntimeKind.CLI_SUBCOMMAND,
                "",
                60_000L,
                id,
                f.getInt("priority", 50)
        );
    }

    public static List<CliToolEntry> toCliToolEntries(List<SearchDocument> docs) {
        return docs.stream().map(CliGoldenBridge::toCliToolEntry).toList();
    }

    private static List<String> parseCommand(String cmd) {
        if (cmd == null || cmd.isBlank()) {
            return List.of();
        }
        return Arrays.stream(cmd.split("\\s+")).filter(s -> !s.isBlank()).toList();
    }

    private static final class MapHolder {
        private final java.util.Map<String, String> map;

        MapHolder(java.util.Map<String, String> map) {
            this.map = map != null ? map : java.util.Map.of();
        }

        String get(String key, String def) {
            String v = map.get(key);
            return v != null && !v.isBlank() ? v : def;
        }

        int getInt(String key, int def) {
            String v = map.get(key);
            if (v == null || v.isBlank()) {
                return def;
            }
            try {
                return Integer.parseInt(v);
            } catch (NumberFormatException e) {
                return def;
            }
        }
    }
}
