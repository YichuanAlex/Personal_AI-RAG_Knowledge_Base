package com.winning.ihs.agentrt.tools.a2ui;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class A2uiFormIdResolverTest {

    @Test
    void detectsPlaceholderFormIds() {
        assertThat(A2uiFormIdResolver.isPlaceholderFormId("a2ui")).isTrue();
        assertThat(A2uiFormIdResolver.isPlaceholderFormId("a2ui-form")).isTrue();
        assertThat(A2uiFormIdResolver.isPlaceholderFormId("1.资格审核单")).isFalse();
    }

    @Test
    void pickToolFormIdFallsBackToSurfaceId() {
        assertThat(A2uiFormIdResolver.pickToolFormId("a2ui", "illness_summary"))
                .isEqualTo("illness_summary");
        assertThat(A2uiFormIdResolver.pickToolFormId("1.资格审核单", "illness_summary"))
                .isEqualTo("1.资格审核单");
    }
}
