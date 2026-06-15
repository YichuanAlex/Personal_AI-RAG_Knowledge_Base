package com.winning.ihs.agentrt.tools.file;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ApplyPatchToolWrapperTest {

    @TempDir
    Path tempDir;

    @Test
    void applyPatchToolSupportsFreeformPatchSyntax() throws Exception {
        Path file = tempDir.resolve("apply_patch_tool.txt");
        Files.writeString(file, "patch-before\n", StandardCharsets.UTF_8);
        ApplyPatchTool tool = new ApplyPatchTool();

        String patchText = "*** Begin Patch\n" +
                "*** Update File: " + file + "\n" +
                "@@\n" +
                "-patch-before\n" +
                "+patch-after\n" +
                "*** End Patch";

        Map<String, Object> result = tool.applyPatch(patchText);
        assertThat(result).containsEntry("code", 200);
        assertThat(result).containsEntry("success", true);
        assertThat(Files.readString(file, StandardCharsets.UTF_8)).isEqualTo("patch-after\n");
    }
}
