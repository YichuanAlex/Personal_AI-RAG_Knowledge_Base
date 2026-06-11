package com.winning.ihs.agentrt.base.utils;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/keybind.test.ts 1:1.
 *
 * TS tests Keybind.toString, Keybind.match, and Keybind.parse.
 * Java adaptation: tests the same methods on the Java Keybind class.
 */
class KeybindTest {

    // ================================================================
    // Keybind.toString
    // ================================================================

    @Nested
    class ToString {

        @Test
        void shouldConvertSimpleKeyToString() {
            Keybind.Info info = new Keybind.Info(false, false, false, false, false, "f");
            assertThat(Keybind.toString(info)).isEqualTo("f");
        }

        @Test
        void shouldConvertCtrlModifierToString() {
            Keybind.Info info = new Keybind.Info(true, false, false, false, false, "x");
            assertThat(Keybind.toString(info)).isEqualTo("ctrl+x");
        }

        @Test
        void shouldConvertLeaderKeyToString() {
            Keybind.Info info = new Keybind.Info(false, false, false, false, true, "f");
            assertThat(Keybind.toString(info)).isEqualTo("<leader> f");
        }

        @Test
        void shouldConvertMultipleModifiersToString() {
            Keybind.Info info = new Keybind.Info(true, true, false, false, false, "g");
            assertThat(Keybind.toString(info)).isEqualTo("ctrl+alt+g");
        }

        @Test
        void shouldConvertAllModifiersToString() {
            Keybind.Info info = new Keybind.Info(true, true, true, false, true, "h");
            assertThat(Keybind.toString(info)).isEqualTo("<leader> ctrl+alt+shift+h");
        }

        @Test
        void shouldConvertShiftModifierToString() {
            Keybind.Info info = new Keybind.Info(false, false, true, false, false, "return");
            assertThat(Keybind.toString(info)).isEqualTo("shift+return");
        }

        @Test
        void shouldConvertFunctionKeyToString() {
            Keybind.Info info = new Keybind.Info(false, false, false, false, false, "f2");
            assertThat(Keybind.toString(info)).isEqualTo("f2");
        }

        @Test
        void shouldConvertSpecialKeyToString() {
            Keybind.Info info = new Keybind.Info(false, false, false, false, false, "pgup");
            assertThat(Keybind.toString(info)).isEqualTo("pgup");
        }

        @Test
        void shouldHandleEmptyName() {
            Keybind.Info info = new Keybind.Info(true, false, false, false, false, "");
            assertThat(Keybind.toString(info)).isEqualTo("ctrl");
        }

        @Test
        void shouldHandleOnlyModifiers() {
            Keybind.Info info = new Keybind.Info(true, true, true, false, true, "");
            assertThat(Keybind.toString(info)).isEqualTo("<leader> ctrl+alt+shift");
        }

        @Test
        void shouldHandleOnlyLeaderWithNoOtherParts() {
            Keybind.Info info = new Keybind.Info(false, false, false, false, true, "");
            assertThat(Keybind.toString(info)).isEqualTo("<leader>");
        }

        @Test
        void shouldConvertSuperModifierToString() {
            Keybind.Info info = new Keybind.Info(false, false, false, true, false, "z");
            assertThat(Keybind.toString(info)).isEqualTo("super+z");
        }

        @Test
        void shouldConvertSuperPlusShiftModifierToString() {
            Keybind.Info info = new Keybind.Info(false, false, true, true, false, "z");
            assertThat(Keybind.toString(info)).isEqualTo("super+shift+z");
        }

        @Test
        void shouldHandleSuperWithCtrlModifier() {
            Keybind.Info info = new Keybind.Info(true, false, false, true, false, "a");
            assertThat(Keybind.toString(info)).isEqualTo("ctrl+super+a");
        }

        @Test
        void shouldHandleSuperWithAllModifiers() {
            Keybind.Info info = new Keybind.Info(true, true, true, true, false, "x");
            assertThat(Keybind.toString(info)).isEqualTo("ctrl+alt+super+shift+x");
        }
    }

    // ================================================================
    // Keybind.match
    // ================================================================

    @Nested
    class Match {

        @Test
        void shouldMatchIdenticalKeybinds() {
            Keybind.Info a = new Keybind.Info(true, false, false, false, false, "x");
            Keybind.Info b = new Keybind.Info(true, false, false, false, false, "x");
            assertThat(Keybind.match(a, b)).isTrue();
        }

        @Test
        void shouldNotMatchDifferentKeyNames() {
            Keybind.Info a = new Keybind.Info(true, false, false, false, false, "x");
            Keybind.Info b = new Keybind.Info(true, false, false, false, false, "y");
            assertThat(Keybind.match(a, b)).isFalse();
        }

        @Test
        void shouldNotMatchDifferentModifiers() {
            Keybind.Info a = new Keybind.Info(true, false, false, false, false, "x");
            Keybind.Info b = new Keybind.Info(false, false, false, false, false, "x");
            assertThat(Keybind.match(a, b)).isFalse();
        }

        @Test
        void shouldMatchLeaderKeybinds() {
            Keybind.Info a = new Keybind.Info(false, false, false, false, true, "f");
            Keybind.Info b = new Keybind.Info(false, false, false, false, true, "f");
            assertThat(Keybind.match(a, b)).isTrue();
        }

        @Test
        void shouldNotMatchLeaderVsNonLeader() {
            Keybind.Info a = new Keybind.Info(false, false, false, false, true, "f");
            Keybind.Info b = new Keybind.Info(false, false, false, false, false, "f");
            assertThat(Keybind.match(a, b)).isFalse();
        }

        @Test
        void shouldMatchComplexKeybinds() {
            Keybind.Info a = new Keybind.Info(true, true, false, false, false, "g");
            Keybind.Info b = new Keybind.Info(true, true, false, false, false, "g");
            assertThat(Keybind.match(a, b)).isTrue();
        }

        @Test
        void shouldNotMatchWithOneModifierDifferent() {
            Keybind.Info a = new Keybind.Info(true, true, false, false, false, "g");
            Keybind.Info b = new Keybind.Info(true, true, true, false, false, "g");
            assertThat(Keybind.match(a, b)).isFalse();
        }

        @Test
        void shouldMatchSimpleKeyWithoutModifiers() {
            Keybind.Info a = new Keybind.Info(false, false, false, false, false, "a");
            Keybind.Info b = new Keybind.Info(false, false, false, false, false, "a");
            assertThat(Keybind.match(a, b)).isTrue();
        }

        @Test
        void shouldMatchSuperModifierKeybinds() {
            Keybind.Info a = new Keybind.Info(false, false, false, true, false, "z");
            Keybind.Info b = new Keybind.Info(false, false, false, true, false, "z");
            assertThat(Keybind.match(a, b)).isTrue();
        }

        @Test
        void shouldNotMatchSuperVsNonSuper() {
            Keybind.Info a = new Keybind.Info(false, false, false, true, false, "z");
            Keybind.Info b = new Keybind.Info(false, false, false, false, false, "z");
            assertThat(Keybind.match(a, b)).isFalse();
        }

        @Test
        void shouldMatchUndefinedSuperWithFalseSuper() {
            // TS: undefined super treated as false; Java: default false
            Keybind.Info a = new Keybind.Info(true, false, false, false, false, "c");
            Keybind.Info b = new Keybind.Info(true, false, false, false, false, "c");
            assertThat(Keybind.match(a, b)).isTrue();
        }

        @Test
        void shouldMatchSuperShiftCombination() {
            Keybind.Info a = new Keybind.Info(false, false, true, true, false, "z");
            Keybind.Info b = new Keybind.Info(false, false, true, true, false, "z");
            assertThat(Keybind.match(a, b)).isTrue();
        }

        @Test
        void shouldNotMatchWhenOnlySuperDiffers() {
            Keybind.Info a = new Keybind.Info(true, true, true, true, false, "a");
            Keybind.Info b = new Keybind.Info(true, true, true, false, false, "a");
            assertThat(Keybind.match(a, b)).isFalse();
        }
    }

    // ================================================================
    // Keybind.parse
    // ================================================================

    @Nested
    class Parse {

        @Test
        void shouldParseSimpleKey() {
            List<Keybind.Info> result = Keybind.parse("f");
            assertThat(result).hasSize(1);
            assertThat(result.get(0).isCtrl()).isFalse();
            assertThat(result.get(0).isMeta()).isFalse();
            assertThat(result.get(0).isShift()).isFalse();
            assertThat(result.get(0).isLeader()).isFalse();
            assertThat(result.get(0).getName()).isEqualTo("f");
        }

        @Test
        void shouldParseLeaderKeySyntax() {
            List<Keybind.Info> result = Keybind.parse("<leader>f");
            assertThat(result).hasSize(1);
            assertThat(result.get(0).isCtrl()).isFalse();
            assertThat(result.get(0).isMeta()).isFalse();
            assertThat(result.get(0).isShift()).isFalse();
            assertThat(result.get(0).isLeader()).isTrue();
            assertThat(result.get(0).getName()).isEqualTo("f");
        }

        @Test
        void shouldParseCtrlModifier() {
            List<Keybind.Info> result = Keybind.parse("ctrl+x");
            assertThat(result).hasSize(1);
            assertThat(result.get(0).isCtrl()).isTrue();
            assertThat(result.get(0).isMeta()).isFalse();
            assertThat(result.get(0).isShift()).isFalse();
            assertThat(result.get(0).isLeader()).isFalse();
            assertThat(result.get(0).getName()).isEqualTo("x");
        }

        @Test
        void shouldParseMultipleModifiers() {
            List<Keybind.Info> result = Keybind.parse("ctrl+alt+u");
            assertThat(result).hasSize(1);
            assertThat(result.get(0).isCtrl()).isTrue();
            assertThat(result.get(0).isMeta()).isTrue();
            assertThat(result.get(0).isShift()).isFalse();
            assertThat(result.get(0).isLeader()).isFalse();
            assertThat(result.get(0).getName()).isEqualTo("u");
        }

        @Test
        void shouldParseShiftModifier() {
            List<Keybind.Info> result = Keybind.parse("shift+f2");
            assertThat(result).hasSize(1);
            assertThat(result.get(0).isCtrl()).isFalse();
            assertThat(result.get(0).isMeta()).isFalse();
            assertThat(result.get(0).isShift()).isTrue();
            assertThat(result.get(0).isLeader()).isFalse();
            assertThat(result.get(0).getName()).isEqualTo("f2");
        }

        @Test
        void shouldParseMetaAltModifier() {
            List<Keybind.Info> result = Keybind.parse("meta+g");
            assertThat(result).hasSize(1);
            assertThat(result.get(0).isCtrl()).isFalse();
            assertThat(result.get(0).isMeta()).isTrue();
            assertThat(result.get(0).isShift()).isFalse();
            assertThat(result.get(0).isLeader()).isFalse();
            assertThat(result.get(0).getName()).isEqualTo("g");
        }

        @Test
        void shouldParseLeaderWithModifier() {
            List<Keybind.Info> result = Keybind.parse("<leader>h");
            assertThat(result).hasSize(1);
            assertThat(result.get(0).isCtrl()).isFalse();
            assertThat(result.get(0).isMeta()).isFalse();
            assertThat(result.get(0).isShift()).isFalse();
            assertThat(result.get(0).isLeader()).isTrue();
            assertThat(result.get(0).getName()).isEqualTo("h");
        }

        @Test
        void shouldParseMultipleKeybindsSeparatedByComma() {
            List<Keybind.Info> result = Keybind.parse("ctrl+c,<leader>q");
            assertThat(result).hasSize(2);

            assertThat(result.get(0).isCtrl()).isTrue();
            assertThat(result.get(0).isMeta()).isFalse();
            assertThat(result.get(0).isShift()).isFalse();
            assertThat(result.get(0).isLeader()).isFalse();
            assertThat(result.get(0).getName()).isEqualTo("c");

            assertThat(result.get(1).isCtrl()).isFalse();
            assertThat(result.get(1).isMeta()).isFalse();
            assertThat(result.get(1).isShift()).isFalse();
            assertThat(result.get(1).isLeader()).isTrue();
            assertThat(result.get(1).getName()).isEqualTo("q");
        }

        @Test
        void shouldParseShiftReturnCombination() {
            List<Keybind.Info> result = Keybind.parse("shift+return");
            assertThat(result).hasSize(1);
            assertThat(result.get(0).isShift()).isTrue();
            assertThat(result.get(0).getName()).isEqualTo("return");
        }

        @Test
        void shouldParseCtrlJCombination() {
            List<Keybind.Info> result = Keybind.parse("ctrl+j");
            assertThat(result).hasSize(1);
            assertThat(result.get(0).isCtrl()).isTrue();
            assertThat(result.get(0).getName()).isEqualTo("j");
        }

        @Test
        void shouldHandleNoneValue() {
            List<Keybind.Info> result = Keybind.parse("none");
            assertThat(result).isEmpty();
        }

        @Test
        void shouldHandleSpecialKeys() {
            List<Keybind.Info> result = Keybind.parse("pgup");
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getName()).isEqualTo("pgup");
        }

        @Test
        void shouldHandleFunctionKeys() {
            List<Keybind.Info> result = Keybind.parse("f2");
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getName()).isEqualTo("f2");
        }

        @Test
        void shouldHandleComplexMultiModifierCombination() {
            List<Keybind.Info> result = Keybind.parse("ctrl+alt+g");
            assertThat(result).hasSize(1);
            assertThat(result.get(0).isCtrl()).isTrue();
            assertThat(result.get(0).isMeta()).isTrue();
            assertThat(result.get(0).getName()).isEqualTo("g");
        }

        @Test
        void shouldBeCaseInsensitive() {
            List<Keybind.Info> result = Keybind.parse("CTRL+X");
            assertThat(result).hasSize(1);
            assertThat(result.get(0).isCtrl()).isTrue();
            assertThat(result.get(0).isMeta()).isFalse();
            assertThat(result.get(0).getName()).isEqualTo("x");
        }

        @Test
        void shouldParseSuperModifier() {
            List<Keybind.Info> result = Keybind.parse("super+z");
            assertThat(result).hasSize(1);
            assertThat(result.get(0).isCtrl()).isFalse();
            assertThat(result.get(0).isMeta()).isFalse();
            assertThat(result.get(0).isShift()).isFalse();
            assertThat(result.get(0).isSuperKey()).isTrue();
            assertThat(result.get(0).isLeader()).isFalse();
            assertThat(result.get(0).getName()).isEqualTo("z");
        }

        @Test
        void shouldParseSuperWithShiftModifier() {
            List<Keybind.Info> result = Keybind.parse("super+shift+z");
            assertThat(result).hasSize(1);
            assertThat(result.get(0).isCtrl()).isFalse();
            assertThat(result.get(0).isMeta()).isFalse();
            assertThat(result.get(0).isShift()).isTrue();
            assertThat(result.get(0).isSuperKey()).isTrue();
            assertThat(result.get(0).getName()).isEqualTo("z");
        }

        @Test
        void shouldParseMultipleKeybindsWithSuper() {
            List<Keybind.Info> result = Keybind.parse("ctrl+-,super+z");
            assertThat(result).hasSize(2);

            assertThat(result.get(0).isCtrl()).isTrue();
            assertThat(result.get(0).getName()).isEqualTo("-");

            assertThat(result.get(1).isSuperKey()).isTrue();
            assertThat(result.get(1).getName()).isEqualTo("z");
        }
    }
}