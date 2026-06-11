package com.winning.ihs.agentrt.core.skills;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SlashSkillRegistry 单元测试 — trigger 注册、冲突检测、hidden 过滤、resolve、isSlashSkill。
 */
class SlashSkillRegistryTest {

    private SlashSkillRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new SlashSkillRegistry();
    }

    private SkillInfo makeSkill(String name, String trigger, boolean hidden) {
        return SkillInfo.builder()
                .name(name)
                .description("test skill " + name)
                .metadata(SkillMetadata.builder()
                        .trigger(trigger)
                        .hidden(hidden)
                        .build())
                .build();
    }

    private SkillInfo makeSkill(String name) {
        return makeSkill(name, null, false);
    }

    // --- register() 测试 ---
    @Nested
    @DisplayName("register() 注册场景")
    class RegisterTests {

        @Test
        @DisplayName("trigger 为 null → 仅注册 /name")
        void triggerNull_registersOnlySlashName() {
            SkillInfo skill = makeSkill("devctl", null, false);
            registry.register(List.of(skill));

            assertNotNull(registry.resolve("/devctl"));
            assertNull(registry.resolve("/dc"));
        }

        @Test
        @DisplayName("trigger 有值 → 注册 /name + trigger 别名")
        void triggerPresent_registersBothSlashNameAndAlias() {
            SkillInfo skill = makeSkill("devctl", "/dc", false);
            registry.register(List.of(skill));

            assertNotNull(registry.resolve("/devctl"));
            assertNotNull(registry.resolve("/dc"));
        }

        @Test
        @DisplayName("trigger 不带 / 前缀 → 自动加 / 前缀")
        void triggerWithoutSlash_autoAddsSlash() {
            SkillInfo skill = makeSkill("devctl", "dc", false);
            registry.register(List.of(skill));

            assertNotNull(registry.resolve("/dc"));
            assertNull(registry.resolve("dc"));
        }

        @Test
        @DisplayName("trigger 带 / 前缀 → 不重复加 /")
        void triggerWithSlash_noDuplicateSlash() {
            SkillInfo skill = makeSkill("devctl", "/dc", false);
            registry.register(List.of(skill));

            assertNotNull(registry.resolve("/dc"));
            assertNull(registry.resolve("//dc"));
        }

        @Test
        @DisplayName("hidden 技能 → 不注册任何斜杠命令")
        void hiddenSkill_noSlashCommand() {
            SkillInfo skill = makeSkill("internal", null, true);
            registry.register(List.of(skill));

            assertNull(registry.resolve("/internal"));
            assertFalse(registry.isSlashSkill("/internal"));
        }

        @Test
        @DisplayName("hidden 技能带 trigger → 也不注册")
        void hiddenSkillWithTrigger_noSlashCommand() {
            SkillInfo skill = makeSkill("internal", "/int", true);
            registry.register(List.of(skill));

            assertNull(registry.resolve("/internal"));
            assertNull(registry.resolve("/int"));
        }

        @Test
        @DisplayName("trigger 冲突 → 后注册者跳过，日志警告")
        void triggerConflict_skipsSecondAlias() {
            SkillInfo first = makeSkill("devctl", "/dc", false);
            SkillInfo second = makeSkill("devctl2", "/dc", false);
            registry.register(Arrays.asList(first, second));

            // 别名 /dc 应指向 first（先注册）
            assertEquals(first, registry.resolve("/dc"));
            // 两个技能的 /name 都应注册
            assertNotNull(registry.resolve("/devctl"));
            assertNotNull(registry.resolve("/devctl2"));
        }

        @Test
        @DisplayName("同名技能 → 后注册者覆盖 /name 映射")
        void sameName_laterOverrides() {
            SkillInfo first = makeSkill("devctl", null, false);
            SkillInfo second = makeSkill("devctl", null, false);
            registry.register(Arrays.asList(first, second));

            // 因为 register 先 clear 再遍历，同一轮注册中后出现的覆盖前面的
            assertEquals(second, registry.resolve("/devctl"));
        }

        @Test
        @DisplayName("空列表 → 无任何注册")
        void emptyList_noCommands() {
            registry.register(Collections.emptyList());
            assertTrue(registry.listSlashCommands().isEmpty());
        }

        @Test
        @DisplayName("trigger 为空字符串 → 不注册别名")
        void triggerEmptyString_noAlias() {
            SkillInfo skill = makeSkill("devctl", "", false);
            registry.register(List.of(skill));

            assertNotNull(registry.resolve("/devctl"));
            // 空字符串不生成别名
        }
    }

    // --- resolve() 测试 ---
    @Nested
    @DisplayName("resolve() 查找场景")
    class ResolveTests {

        @BeforeEach
        void registerSkills() {
            SkillInfo devctl = makeSkill("devctl", "/dc", false);
            SkillInfo verify = makeSkill("verify", "/v", false);
            registry.register(Arrays.asList(devctl, verify));
        }

        @Test
        @DisplayName("按 /name 前缀查找")
        void resolveBySlashName() {
            assertNotNull(registry.resolve("/devctl"));
            assertNotNull(registry.resolve("/verify"));
        }

        @Test
        @DisplayName("按 trigger 别名查找")
        void resolveByTriggerAlias() {
            assertNotNull(registry.resolve("/dc"));
            assertNotNull(registry.resolve("/v"));
        }

        @Test
        @DisplayName("未注册的命令 → 返回 null")
        void resolveUnregistered_returnsNull() {
            assertNull(registry.resolve("/unknown"));
        }

        @Test
        @DisplayName("不带 / 前缀 → 返回 null")
        void resolveWithoutSlash_returnsNull() {
            assertNull(registry.resolve("devctl"));
        }
    }

    // --- isSlashSkill() 测试 ---
    @Nested
    @DisplayName("isSlashSkill() 判断场景")
    class IsSlashSkillTests {

        @BeforeEach
        void registerSkills() {
            SkillInfo devctl = makeSkill("devctl", "/dc", false);
            registry.register(List.of(devctl));
        }

        @Test
        @DisplayName("已注册 /name → true")
        void registeredSlashName_returnsTrue() {
            assertTrue(registry.isSlashSkill("/devctl"));
        }

        @Test
        @DisplayName("已注册 trigger 别名 → true")
        void registeredTriggerAlias_returnsTrue() {
            assertTrue(registry.isSlashSkill("/dc"));
        }

        @Test
        @DisplayName("未注册命令 → false")
        void unregisteredCommand_returnsFalse() {
            assertFalse(registry.isSlashSkill("/unknown"));
        }

        @Test
        @DisplayName("null 输入 → false")
        void nullInput_returnsFalse() {
            assertFalse(registry.isSlashSkill(null));
        }

        @Test
        @DisplayName("不带 / 前缀 → false")
        void noSlashPrefix_returnsFalse() {
            assertFalse(registry.isSlashSkill("devctl"));
        }
    }

    // --- listSlashCommands() 测试 ---
    @Nested
    @DisplayName("listSlashCommands() 列表场景")
    class ListSlashCommandsTests {

        @Test
        @DisplayName("多个技能 → 列出所有 /name + trigger 别名")
        void multipleSkills_listsAllCommands() {
            SkillInfo devctl = makeSkill("devctl", "/dc", false);
            SkillInfo verify = makeSkill("verify", null, false);
            registry.register(Arrays.asList(devctl, verify));

            List<String> commands = registry.listSlashCommands();
            assertEquals(3, commands.size()); // /devctl, /dc, /verify
            assertTrue(commands.contains("/devctl"));
            assertTrue(commands.contains("/dc"));
            assertTrue(commands.contains("/verify"));
        }
    }
}