package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.asset.dgspace.DgSpacePaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** 列出 materialsRoot 顶层条目（供 system prompt 摘要）。 */
public final class MaterialsLister {

    private static final int MAX_ENTRIES = 20;

    private MaterialsLister() {}

    public static List<String> listTopLevel(Path materialsRoot) {
        if (materialsRoot == null || !Files.isDirectory(materialsRoot)) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        try (Stream<Path> stream = Files.list(materialsRoot)) {
            for (Path entry : stream.sorted().toList()) {
                if (names.size() >= MAX_ENTRIES) break;
                String name = entry.getFileName().toString();
                if (DgSpacePaths.HIDDEN_DIRS.contains(name)) continue;
                if (Files.isDirectory(entry)) {
                    names.add(name + "/");
                } else {
                    names.add(name);
                }
            }
        } catch (IOException ignored) {
            return List.of();
        }
        return List.copyOf(names);
    }
}
