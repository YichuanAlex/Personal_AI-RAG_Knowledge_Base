package com.winning.ihs.agentrt.rest.loader;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WinexAuthEncryptorTest {

    @Test
    void encryptsCs004AndPassword1LikePortal() {
        assertThat(WinexAuthEncryptor.encryptUsername("cs004")).isEqualTo("7gKYK61wVrsKYMA1TyTMuw==");
        assertThat(WinexAuthEncryptor.encryptPassword("1")).isEqualTo("zqBhi61riFx1tuIWOJd/ag==");
    }

    @Test
    void resolveSkipsWhenAlreadyCipher() {
        assertThat(WinexAuthEncryptor.resolveUsername("7gKYK61wVrsKYMA1TyTMuw==", false))
                .isEqualTo("7gKYK61wVrsKYMA1TyTMuw==");
        assertThat(WinexAuthEncryptor.resolveUsername("cs004", true))
                .isEqualTo("7gKYK61wVrsKYMA1TyTMuw==");
    }
}
