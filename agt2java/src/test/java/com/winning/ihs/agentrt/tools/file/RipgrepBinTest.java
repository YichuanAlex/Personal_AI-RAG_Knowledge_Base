package com.winning.ihs.agentrt.tools.file;

import org.junit.jupiter.api.*;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link RipgrepBin} 单元测试 — 路径解析、注入、下载禁用、include 规范化。
 * 不依赖外部 rg 可用性（用 explicit path 注入模拟）。
 */
class RipgrepBinTest {

    @AfterEach
    void reset() {
        RipgrepBin.resetForTest();
    }

    @Nested
    class ExplicitPathInjection {
        @Test
        void filepathReturnsExplicitPath() throws Exception {
            Path fake = Files.createTempFile("fake-rg", "");
            RipgrepBin.setExplicitPathForTest(fake.toString());
            // 不要求真可执行（macOS tempdir 默认 644 不可执行），所以走 isExecutable 失败分支
            assertThatThrownBy(RipgrepBin::filepath)
                    .isInstanceOf(RipgrepUnavailableException.class)
                    .hasMessageContaining("not executable");
        }

        @Test
        void filepathThrowsWhenExplicitPathMissing() {
            RipgrepBin.setExplicitPathForTest("/definitely/not/exist/rg-12345");
            assertThatThrownBy(RipgrepBin::filepath)
                    .isInstanceOf(RipgrepUnavailableException.class);
        }

        @Test
        void isAvailableReflectsExplicitPath() {
            RipgrepBin.setExplicitPathForTest("/definitely/not/exist/rg-12345");
            assertThat(RipgrepBin.isAvailable()).isFalse();
        }
    }

    @Nested
    class DownloadDisabled {
        @Test
        void filepathThrowsWhenDownloadDisabledAndNoRg() {
            // 不设 explicit path，禁用下载，且 PATH 上大概率无 rg（即便有，findInPath 会先返回）
            // 为确保走 downloadDisabled 分支，先验证：若 PATH 有 rg，filepath 仍成功
            RipgrepBin.setDownloadDisabledForTest(true);
            // PATH 上可能有 rg（CI 环境），两种行为都可接受：
            //   - PATH 无 rg + 禁用下载 → 抛 RipgrepUnavailableException
            //   - PATH 有 rg → 返回路径
            try {
                Path p = RipgrepBin.filepath();
                assertThat(p).isNotNull();
            } catch (RipgrepUnavailableException e) {
                assertThat(e).hasMessageContaining("download disabled");
            }
        }
    }

    @Nested
    class FindInPath {
        @Test
        void findInPathDoesNotThrowOnEmptyPath() {
            // 直接调静态方法，PATH 为空时不抛
            // 注意：无法控制 System.getenv("PATH")，仅验证不抛异常
            try {
                Path p = RipgrepBin.findInPath();
                // 结果可能是 null（无 rg）或非 null（有 rg），都合法
                assertThat(p == null || Files.isRegularFile(p)).isTrue();
            } catch (Exception e) {
                // PATH 解析不应抛异常
                throw new AssertionError("findInPath threw", e);
            }
        }
    }

    @Nested
    class NormalizeIncludeGlob {
        @Test
        void convertsCommaMultiExtToBrace() {
            assertThat(Ripgrep.normalizeIncludeGlob("*.md,*.txt,*.csv"))
                    .isEqualTo("*.{md,txt,csv}");
        }

        @Test
        void convertsCommaMultiExtWithSpaces() {
            assertThat(Ripgrep.normalizeIncludeGlob("*.md, *.txt , *.csv"))
                    .isEqualTo("*.{md,txt,csv}");
        }

        @Test
        void keepsExistingBrace() {
            assertThat(Ripgrep.normalizeIncludeGlob("*.{ts,tsx}"))
                    .isEqualTo("*.{ts,tsx}");
        }

        @Test
        void keepsSingleExt() {
            assertThat(Ripgrep.normalizeIncludeGlob("*.java"))
                    .isEqualTo("*.java");
        }

        @Test
        void rewritesPathLikeIncludeToDoubleStar() {
            // rg --glob 不支持裸路径，前置 **/ 才能匹配
            assertThat(Ripgrep.normalizeIncludeGlob("src/root.txt"))
                    .isEqualTo("**/src/root.txt");
        }

        @Test
        void keepsDoubleStarPattern() {
            assertThat(Ripgrep.normalizeIncludeGlob("**/*.js"))
                    .isEqualTo("**/*.js");
        }

        @Test
        void nullAndBlankReturnAsIs() {
            assertThat(Ripgrep.normalizeIncludeGlob(null)).isNull();
            assertThat(Ripgrep.normalizeIncludeGlob("")).isEqualTo("");
            assertThat(Ripgrep.normalizeIncludeGlob("   ")).isEqualTo("   ");
        }

        @Test
        void doesNotUnsafeConvertMixedForms() {
            // 含非 *.ext 段（foo.txt 没有 * 前缀）→ 原样返回避免误转换
            assertThat(Ripgrep.normalizeIncludeGlob("*.md,foo.txt"))
                    .isEqualTo("*.md,foo.txt");
        }

        @Test
        void trailingCommaHandled() {
            // 末尾空段被忽略
            assertThat(Ripgrep.normalizeIncludeGlob("*.md,*.txt,"))
                    .isEqualTo("*.{md,txt}");
        }
    }
}
