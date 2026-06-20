package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.core.project.Instance;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;

/** 项目级 instructions 文件加载（AGENTS.md / CLAUDE.md 等）。 */
final class InstructionsLoader extends AbsSysPromptBuilder {

    private static final Logger log = LoggerFactory.getLogger(InstructionsLoader.class);
    private static final String[] INSTRUCTION_FILES = {"AGENTS.md", "CLAUDE.md", ".llmbrain/instructions.md"};

    static final InstructionsLoader INSTANCE = new InstructionsLoader();

    private InstructionsLoader() {
        super("instructions");
    }

    @Override
    public String build(SysPromptContext ctx) {
        return buildInstructionsSegment();
    }

    static String buildInstructionsSegment() {
        String instructionContent = loadInstructionPrompt();
        if (instructionContent == null || instructionContent.isEmpty()) {
            return "";
        }
        return "<instructions>\n" + instructionContent + "\n</instructions>";
    }

    static String loadInstructionPrompt() {
        String cwd = Instance.directory();
        StringBuilder content = new StringBuilder();
        for (String fileName : INSTRUCTION_FILES) {
            Path filePath = Path.of(cwd, fileName);
            if (!Files.exists(filePath)) {
                continue;
            }
            try {
                String fileContent = Files.readString(filePath);
                if (!fileContent.isEmpty()) {
                    content.append("=== ").append(fileName).append(" ===\n").append(fileContent).append("\n\n");
                }
            } catch (Exception e) {
                log.warn("Failed to read instruction file {}: {}", fileName, e.getMessage());
            }
        }
        return content.toString();
    }
}
