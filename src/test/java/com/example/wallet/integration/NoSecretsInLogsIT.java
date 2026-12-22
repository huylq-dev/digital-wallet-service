package com.example.wallet.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.wallet.common.logging.LogMasker;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * Runs every auth flow, including the failing ones, and checks that nothing sensitive reached the
 * log: no password, no token, no secret, and account numbers only masked.
 */
@ExtendWith(OutputCaptureExtension.class)
class NoSecretsInLogsIT extends AbstractIntegrationTest {

  @Test
  void passwordsTokensAndSecretsNeverReachTheLog(CapturedOutput output) throws Exception {
    String username = uniqueUsername();
    // Generated per run so no password literal sits in the source (secret scanners flag those).
    String password = "pw-" + UUID.randomUUID();
    String wrongPassword = "wrong-" + UUID.randomUUID();

    register(username, password);
    JsonNode first = login(username, password);
    postJson("/api/v1/auth/login", Map.of("username", username, "password", wrongPassword));
    JsonNode second =
        body(
            postJson(
                "/api/v1/auth/refresh",
                Map.of("refreshToken", first.get("refreshToken").asText())));
    // Replaying the old refresh token takes the reuse-detection path, which logs a warning.
    postJson("/api/v1/auth/refresh", Map.of("refreshToken", first.get("refreshToken").asText()));
    postJson("/api/v1/auth/logout", Map.of("refreshToken", second.get("refreshToken").asText()));

    String accountNo =
        jdbc.queryForObject(
            "SELECT w.account_no FROM wallets w JOIN users u ON u.id = w.user_id WHERE u.username = ?",
            String.class,
            username);
    String logs = output.getAll();

    assertThat(logs).contains("registered"); // the capture works and the flows were logged
    assertThat(logs)
        .doesNotContain(password)
        .doesNotContain(wrongPassword)
        .doesNotContain(first.get("accessToken").asText())
        .doesNotContain(first.get("refreshToken").asText())
        .doesNotContain(second.get("accessToken").asText())
        .doesNotContain(second.get("refreshToken").asText())
        .doesNotContain("test-only-jwt-secret")
        .doesNotContain(ADMIN_PASSWORD)
        .doesNotContain(accountNo)
        .contains(LogMasker.maskAccountNo(accountNo));
  }
}
