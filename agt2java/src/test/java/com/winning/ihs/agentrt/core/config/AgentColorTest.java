package com.winning.ihs.agentrt.core.config;

import com.winning.ihs.agentrt.base.utils.Color;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/config/agent-color.test.ts 1:1.
 *
 * NOTE: TS test has 3 parts:
 * 1. "agent color parsed from project config" -- requires Instance/Config/AgentSvc which are not ported yet
 * 2. "Agent.get includes color from config" -- same, requires config system
 * 3. "Color.hexToAnsiBold" -- purely tests Color utility, can be fully ported
 *
 * Since the Java project config system (Instance.provide, Config.get, AgentSvc.get) does not exist yet,
 * only the Color utility tests are ported. Agent color config tests will be added when the config system is ported.
 */
class AgentColorTest {

    @Nested
    class ColorIsValidHex {

        @Test
        void validHexReturnsTrue() {
            assertThat(Color.isValidHex("#FFA500")).isTrue();
            assertThat(Color.isValidHex("#A855F7")).isTrue();
            assertThat(Color.isValidHex("#000000")).isTrue();
            assertThat(Color.isValidHex("#FFFFFF")).isTrue();
        }

        @Test
        void invalidHexReturnsFalse() {
            assertThat(Color.isValidHex(null)).isFalse();
            assertThat(Color.isValidHex("")).isFalse();
            assertThat(Color.isValidHex("#FFF")).isFalse();
            assertThat(Color.isValidHex("FFA500")).isFalse();
            assertThat(Color.isValidHex("#GGGGGG")).isFalse();
        }
    }

    @Nested
    class ColorHexToAnsiBold {

        @Test
        void convertsValidHexToAnsi() {
            String result = Color.hexToAnsiBold("#FFA500");
            assertThat(result).isEqualTo("\u001b[38;2;255;165;0m\u001b[1m");
        }

        @Test
        void convertsAnotherValidHex() {
            String result = Color.hexToAnsiBold("#A855F7");
            assertThat(result).isEqualTo("\u001b[38;2;168;85;247m\u001b[1m");
        }

        @Test
        void returnsNullForInvalidHex() {
            assertThat(Color.hexToAnsiBold(null)).isNull();
            assertThat(Color.hexToAnsiBold("")).isNull();
            assertThat(Color.hexToAnsiBold("#FFF")).isNull();
            assertThat(Color.hexToAnsiBold("FFA500")).isNull();
            assertThat(Color.hexToAnsiBold("#GGGGGG")).isNull();
        }
    }

    @Nested
    class ColorHexToRgb {

        @Test
        void parsesHexToRgbComponents() {
            int[] rgb = Color.hexToRgb("#FFA500");
            assertThat(rgb[0]).isEqualTo(255);
            assertThat(rgb[1]).isEqualTo(165);
            assertThat(rgb[2]).isEqualTo(0);
        }

        @Test
        void parsesBlackHex() {
            int[] rgb = Color.hexToRgb("#000000");
            assertThat(rgb[0]).isEqualTo(0);
            assertThat(rgb[1]).isEqualTo(0);
            assertThat(rgb[2]).isEqualTo(0);
        }

        @Test
        void parsesWhiteHex() {
            int[] rgb = Color.hexToRgb("#FFFFFF");
            assertThat(rgb[0]).isEqualTo(255);
            assertThat(rgb[1]).isEqualTo(255);
            assertThat(rgb[2]).isEqualTo(255);
        }
    }
}