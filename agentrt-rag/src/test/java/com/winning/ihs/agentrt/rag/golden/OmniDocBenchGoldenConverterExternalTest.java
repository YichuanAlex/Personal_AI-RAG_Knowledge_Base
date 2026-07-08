package com.winning.ihs.agentrt.rag.golden;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class OmniDocBenchGoldenConverterExternalTest {

    @Test
    void convertsExternalOmniDocBenchJsonWhenConfigured() throws Exception {
        String input = System.getProperty("omnidocbench.input");
        String output = System.getProperty("omnidocbench.output");
        int limit = Integer.parseInt(System.getProperty("omnidocbench.limit", "30"));
        assumeTrue(input != null && output != null, "set -Domnidocbench.input and -Domnidocbench.output to generate files");

        var files = new OmniDocBenchGoldenConverter().write(Path.of(input), Path.of(output), limit);

        assertFalse(files.isEmpty());
    }
}
