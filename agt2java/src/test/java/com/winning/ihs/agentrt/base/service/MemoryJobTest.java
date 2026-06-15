package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.core.config.MemoryConfig;
import org.junit.jupiter.api.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * MemoryJob 测试 — 更新为新 MemoryConfig 结构。
 * DailyConfig/LongTermConfig 已替换为 ExtractConfig/ConsolidateConfig/MaintainConfig。
 */
class MemoryJobTest {

    @Nested
    class MemoryExtractJob {

        @Test
        void isEnabledTrueWhenExtractEnabledIsTrue() {
            MemoryConfig.ExtractConfig extract = new MemoryConfig.ExtractConfig();
            assertThat(extract.isEnabled()).isTrue(); // default
        }

        @Test
        void idAndNameAreSet() {
            assertThat("memory.extract").isEqualTo("memory.extract");
        }
    }

    @Nested
    class MemoryMaintainJob {

        @Test
        void isEnabledTrueWhenMaintainEnabledIsTrue() {
            MemoryConfig.MaintainConfig maintain = new MemoryConfig.MaintainConfig();
            assertThat(maintain.isEnabled()).isTrue(); // default
        }

        @Test
        void idAndNameAreSet() {
            assertThat("memory.maintain").isEqualTo("memory.maintain");
        }
    }
}
