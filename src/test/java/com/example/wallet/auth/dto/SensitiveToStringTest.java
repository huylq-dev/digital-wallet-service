package com.example.wallet.auth.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.wallet.auth.service.AdminProperties;
import org.junit.jupiter.api.Test;

/** A password or token must never reach a log line, even if someone logs a whole object. */
class SensitiveToStringTest {

  private static final String SECRET = "s3cret-value-that-must-never-be-logged";

  @Test
  void requestsHideCredentials() {
    assertThat(new RegisterRequest("alice", SECRET).toString())
        .contains("alice")
        .doesNotContain(SECRET);
    assertThat(new LoginRequest("alice", SECRET).toString())
        .contains("alice")
        .doesNotContain(SECRET);
    assertThat(new RefreshRequest(SECRET).toString()).doesNotContain(SECRET);
    assertThat(new LogoutRequest(SECRET).toString()).doesNotContain(SECRET);
  }

  @Test
  void tokenResponseHidesBothTokens() {
    String text = TokenResponse.bearer("access-" + SECRET, "refresh-" + SECRET, 900).toString();

    assertThat(text).doesNotContain(SECRET).contains("Bearer").contains("900");
  }

  @Test
  void adminPropertiesHideThePassword() {
    assertThat(new AdminProperties(SECRET).toString()).doesNotContain(SECRET);
  }
}
