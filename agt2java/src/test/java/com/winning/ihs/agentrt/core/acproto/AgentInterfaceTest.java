package com.winning.ihs.agentrt.core.acproto;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/acproto/agent-interface.test.ts 1:1.
 *
 * TS tests that AcprotoAgent implements the ACPAgent interface at both
 * type level and runtime level. Java adaptation: verifies that
 * AcprotoAgent has all the required methods for ACP protocol compliance.
 */
class AgentInterfaceTest {

    // ================================================================
    // Interface compliance — mirrors TS type-level and runtime verification
    // ================================================================

    @Nested
    class InterfaceCompliance {

        /**
         * TS: verifies that AcprotoAgent implements all SDK-checked methods.
         * Java: verifies that AcprotoAgent has corresponding method signatures.
         */
        @Test
        void agentHasAllRequiredMethods() {
            // Methods that the ACP protocol expects
            String[] requiredMethods = {
                    "getName", "setName",
                    "getPrompt", "setPrompt",
                    "getMode", "setMode",
                    "getCapabilities", "setCapabilities",
                    "builder"
            };

            Class<AcprotoAgent> agentClass = AcprotoAgent.class;

            for (String methodName : requiredMethods) {
                assertThat(hasMethod(agentClass, methodName))
                        .withFailMessage("Missing method: " + methodName)
                        .isTrue();
            }
        }

        @Test
        void agentBuilderCreatesValidAgent() {
            // TS: verifies Agent can be instantiated with all fields
            AcprotoAgent agent = AcprotoAgent.builder()
                    .name("test-agent")
                    .prompt("You are a helpful assistant")
                    .mode("editor")
                    .capabilities(List.of("toolcall", "attachment"))
                    .build();

            assertThat(agent.getName()).isEqualTo("test-agent");
            assertThat(agent.getPrompt()).isEqualTo("You are a helpful assistant");
            assertThat(agent.getMode()).isEqualTo("editor");
            assertThat(agent.getCapabilities()).containsExactly("toolcall", "attachment");
        }
    }

    private boolean hasMethod(Class<?> clazz, String methodName) {
        for (Method method : clazz.getMethods()) {
            if (method.getName().equals(methodName)) return true;
        }
        return false;
    }
}