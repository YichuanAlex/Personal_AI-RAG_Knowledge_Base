package com.winning.ihs.agentic.modules.auth.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UserCodeNormalizerTest {

    @Test
    void replacesDotWithDotLiteral() {
        assertEquals("ldotxl", UserCodeNormalizer.fromAccountAd("l.xl"));
    }

    @Test
    void replacesAllDots() {
        assertEquals("adotbdotc", UserCodeNormalizer.fromAccountAd("a.b.c"));
    }

    @Test
    void blankReturnsEmpty() {
        assertEquals("", UserCodeNormalizer.fromAccountAd(null));
        assertEquals("", UserCodeNormalizer.fromAccountAd("  "));
    }
}
