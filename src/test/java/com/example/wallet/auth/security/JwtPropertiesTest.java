package com.example.wallet.auth.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class JwtPropertiesTest {

  private static JwtProperties with(String secret) {
    return new JwtProperties(secret, "wallet-service", Duration.ofMinutes(15), Duration.ofDays(7));
  }

  @Test
  void aSecretOf32BytesIsAccepted() {
    assertThatCode(() -> with("x".repeat(32))).doesNotThrowAnyException();
  }

  @Test
  void aSecretUnder32BytesStopsTheApplication() {
    assertThatThrownBy(() -> with("x".repeat(31)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("32 bytes");
  }

  @Test
  void aMissingSecretStopsTheApplication() {
    assertThatThrownBy(() -> with(null)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void multiByteCharactersCountAsBytesNotCharacters() {
    // 16 characters but 32 bytes in UTF-8
    assertThatCode(() -> with("é".repeat(16))).doesNotThrowAnyException();
  }

  @Test
  void theSecretNeverAppearsInToString() {
    String secret = "super-secret-value-that-must-not-leak-123";

    assertThat(with(secret).toString()).doesNotContain(secret);
  }
}
