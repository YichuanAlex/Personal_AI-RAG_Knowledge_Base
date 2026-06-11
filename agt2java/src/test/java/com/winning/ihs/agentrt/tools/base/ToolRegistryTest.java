package com.winning.ihs.agentrt.tools.base;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;

import java.lang.reflect.Field;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Mirrors TS test/tool/registry.test.ts 1:1.
 *
 * TS ToolRegistry loads tools dynamically from .llmbrain/tool (singular) and
 * .llmbrain/tools (plural) directories using Bun runtime.
 * Java ToolRegistry uses a static Map<String, ToolCallback> registry, where
 * tools are registered via register(toolName, callback).
 *
 * Adaptation: since Java cannot dynamically load TS files, we test the
 * equivalent behavior: register a tool, then verify ids() contains it.
 * We also test the static registry is properly managed.
 *
 * NOTE: We clear the static registry before each test to avoid cross-test pollution.
 */
class ToolRegistryTest {

    /** Clear the static registry before each test to isolate test state */
    @BeforeEach
    void clearRegistry() throws Exception {
        Field registryField = ToolRegistry.class.getDeclaredField("registry");
        registryField.setAccessible(true);
        Map<String, ToolCallback> registry = (Map<String, ToolCallback>) registryField.get(null);
        registry.clear();
    }

    @Nested
    class RegisterAndIds {

        @Test
        void idsReturnsEmptyWhenNoToolsRegistered() {
            // TS: loads from empty .llmbrain/tool directory — no tools found
            assertThat(ToolRegistry.ids()).isEmpty();
        }

        @Test
        void registerAddsToolAndIdsListsIt() {
            // TS: loads tools from .llmbrain/tool (singular) directory
            // Java: register a mock ToolCallback with name "hello"
            ToolCallback callback = mock(ToolCallback.class);
            ToolRegistry.register("hello", callback);

            assertThat(ToolRegistry.ids()).contains("hello");
        }

        @Test
        void registerMultipleToolsAndIdsListsAll() {
            // TS: loads tools from .llmbrain/tools (plural) directory
            ToolCallback helloCallback = mock(ToolCallback.class);
            ToolCallback bashCallback = mock(ToolCallback.class);
            ToolRegistry.register("hello", helloCallback);
            ToolRegistry.register("bash", bashCallback);

            assertThat(ToolRegistry.ids()).containsExactlyInAnyOrder("hello", "bash");
        }

        @Test
        void registerSameIdTwiceOverwritesFirst() {
            // TS: registering the same tool name would overwrite
            ToolCallback first = mock(ToolCallback.class);
            ToolCallback second = mock(ToolCallback.class);
            ToolRegistry.register("hello", first);
            ToolRegistry.register("hello", second);

            assertThat(ToolRegistry.ids()).containsExactly("hello");
            assertThat(ToolRegistry.all()).hasSize(1);
        }
    }
}