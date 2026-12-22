package com.example.wallet.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.wallet.common.crypto.Hashing;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/** Register, login, refresh and logout against real Postgres and Redis. */
class AuthFlowIT extends AbstractIntegrationTest {

  private static Map<String, String> credentials(String username, String password) {
    return Map.of("username", username, "password", password);
  }

  private MvcResult refresh(String refreshToken) throws Exception {
    return postJson("/api/v1/auth/refresh", Map.of("refreshToken", refreshToken));
  }

  // --- register ---

  @Test
  void registerCreatesTheUserAndAnActiveWalletWithTheDefaultLimit() throws Exception {
    String username = uniqueUsername();

    MvcResult result = postJson("/api/v1/auth/register", credentials(username, PASSWORD));

    assertThat(result.getResponse().getStatus()).isEqualTo(201);
    JsonNode response = body(result);
    assertThat(response.get("username").asText()).isEqualTo(username);
    assertThat(response.has("password")).isFalse();
    assertThat(response.has("passwordHash")).isFalse();

    Map<String, Object> user =
        jdbc.queryForMap("SELECT id, role, password_hash FROM users WHERE username = ?", username);
    assertThat(user.get("role")).isEqualTo("USER");
    assertThat((String) user.get("password_hash")).startsWith("$2").doesNotContain(PASSWORD);

    Map<String, Object> wallet =
        jdbc.queryForMap(
            "SELECT account_no, balance, daily_limit, status FROM wallets WHERE user_id = ?",
            user.get("id"));
    assertThat((String) wallet.get("account_no")).matches("[0-9]{10}");
    assertThat(wallet.get("status")).isEqualTo("ACTIVE");
    assertThat((java.math.BigDecimal) wallet.get("balance")).isEqualByComparingTo("0");
    assertThat((java.math.BigDecimal) wallet.get("daily_limit")).isEqualByComparingTo("50000000");
  }

  @Test
  void usernamesAreCaseInsensitive() throws Exception {
    String username = uniqueUsername();

    postJson("/api/v1/auth/register", credentials(username.toUpperCase(), PASSWORD));

    Integer stored =
        jdbc.queryForObject(
            "SELECT count(*) FROM users WHERE username = ?", Integer.class, username);
    assertThat(stored).isEqualTo(1);

    MvcResult again = postJson("/api/v1/auth/register", credentials(username, PASSWORD));
    assertThat(again.getResponse().getStatus()).isEqualTo(409);
    assertThat(body(again).get("code").asText()).isEqualTo("USERNAME_TAKEN");
    assertThat(login(username.toUpperCase(), PASSWORD).has("accessToken")).isTrue();
  }

  @Test
  void registeringTheSeededAdminNameIsRejected() throws Exception {
    MvcResult result = postJson("/api/v1/auth/register", credentials("admin", PASSWORD));

    assertThat(result.getResponse().getStatus()).isEqualTo(409);
  }

  @Test
  void invalidRegistrationsAre400AndStoreNothing() throws Exception {
    String username = uniqueUsername();
    String tooLongInBytes = "é".repeat(40); // 40 characters but 80 bytes

    for (Map<String, String> bad :
        java.util.List.of(
            credentials(username, "short"),
            credentials(username, "x".repeat(73)),
            credentials(username, tooLongInBytes),
            credentials("ab", PASSWORD),
            credentials("has space", PASSWORD),
            credentials("bad/char", PASSWORD))) {
      MvcResult result = postJson("/api/v1/auth/register", bad);
      assertThat(result.getResponse().getStatus()).as(bad.toString()).isEqualTo(400);
      assertThat(body(result).get("code").asText()).isIn("VALIDATION_FAILED", "MALFORMED_REQUEST");
      assertThat(result.getResponse().getContentAsString()).doesNotContain(PASSWORD);
    }
    Integer stored =
        jdbc.queryForObject(
            "SELECT count(*) FROM users WHERE username IN (?, 'ab', 'has space', 'bad/char')",
            Integer.class,
            username);
    assertThat(stored).isZero();
  }

  @Test
  void malformedBodyIs400() throws Exception {
    mvc.perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(
                    "/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{not json"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
  }

  // --- login ---

  @Test
  void loginReturnsABearerPairAndTheAccessTokenWorks() throws Exception {
    String username = uniqueUsername();
    register(username, PASSWORD);

    JsonNode tokens = login(username, PASSWORD);

    assertThat(tokens.get("tokenType").asText()).isEqualTo("Bearer");
    assertThat(tokens.get("expiresIn").asLong()).isEqualTo(900);
    assertThat(tokens.get("refreshToken").asText()).hasSize(43);
    Long userId =
        jdbc.queryForObject("SELECT id FROM users WHERE username = ?", Long.class, username);
    mvc.perform(get("/api/v1/me/ping").header(HttpHeaders.AUTHORIZATION, bearer(tokens)))
        .andExpect(status().isOk())
        .andExpect(content().string(String.valueOf(userId)));
  }

  @Test
  void wrongPasswordAndUnknownUserLookTheSame() throws Exception {
    String username = uniqueUsername();
    register(username, PASSWORD);

    MvcResult wrongPassword =
        postJson("/api/v1/auth/login", credentials(username, "not the password"));
    MvcResult unknownUser =
        postJson("/api/v1/auth/login", credentials(uniqueUsername(), "not the password"));

    for (MvcResult result : java.util.List.of(wrongPassword, unknownUser)) {
      assertThat(result.getResponse().getStatus()).isEqualTo(401);
      assertThat(body(result).get("code").asText()).isEqualTo("INVALID_CREDENTIALS");
      assertThat(body(result).get("detail").asText()).isEqualTo("Invalid username or password");
    }
  }

  @Test
  void theSixthFailedLoginIsThrottledEvenWithTheRightPassword() throws Exception {
    String username = uniqueUsername();
    register(username, PASSWORD);

    for (int attempt = 1; attempt <= 5; attempt++) {
      MvcResult result = postJson("/api/v1/auth/login", credentials(username, "wrong password"));
      assertThat(result.getResponse().getStatus()).as("attempt %d", attempt).isEqualTo(401);
    }

    MvcResult sixth = postJson("/api/v1/auth/login", credentials(username, "wrong password"));
    assertThat(sixth.getResponse().getStatus()).isEqualTo(429);
    assertThat(body(sixth).get("code").asText()).isEqualTo("RATE_LIMITED");
    assertThat(Long.parseLong(sixth.getResponse().getHeader(HttpHeaders.RETRY_AFTER)))
        .isBetween(1L, 900L);

    MvcResult rightPasswordNow = postJson("/api/v1/auth/login", credentials(username, PASSWORD));
    assertThat(rightPasswordNow.getResponse().getStatus()).isEqualTo(429);
  }

  @Test
  void throttlingOneUsernameDoesNotAffectAnother() throws Exception {
    String blocked = uniqueUsername();
    String other = uniqueUsername();
    register(blocked, PASSWORD);
    register(other, PASSWORD);
    for (int attempt = 0; attempt < 6; attempt++) {
      postJson("/api/v1/auth/login", credentials(blocked, "wrong password"));
    }

    assertThat(login(other, PASSWORD).has("accessToken")).isTrue();
  }

  @Test
  void aSuccessfulLoginResetsTheCounter() throws Exception {
    String username = uniqueUsername();
    register(username, PASSWORD);
    for (int attempt = 0; attempt < 4; attempt++) {
      postJson("/api/v1/auth/login", credentials(username, "wrong password"));
    }

    login(username, PASSWORD);

    for (int attempt = 1; attempt <= 5; attempt++) {
      MvcResult result = postJson("/api/v1/auth/login", credentials(username, "wrong password"));
      assertThat(result.getResponse().getStatus()).as("attempt %d", attempt).isEqualTo(401);
    }
    assertThat(
            postJson("/api/v1/auth/login", credentials(username, "wrong password"))
                .getResponse()
                .getStatus())
        .isEqualTo(429);
  }

  @Test
  void theSeededAdminCanLogInWithTheConfiguredPasswordAndHasNoWallet() throws Exception {
    JsonNode tokens = login("admin", ADMIN_PASSWORD);

    mvc.perform(get("/api/v1/admin/ping").header(HttpHeaders.AUTHORIZATION, bearer(tokens)))
        .andExpect(status().isOk());
    Integer wallets =
        jdbc.queryForObject(
            "SELECT count(*) FROM wallets w JOIN users u ON u.id = w.user_id WHERE u.username = 'admin'",
            Integer.class);
    assertThat(wallets).isZero();
    String hash =
        jdbc.queryForObject(
            "SELECT password_hash FROM users WHERE username = 'admin'", String.class);
    assertThat(hash).startsWith("$2").doesNotContain(ADMIN_PASSWORD);
  }

  // --- refresh ---

  @Test
  void refreshGivesANewPairAndTheOldRefreshTokenStopsWorking() throws Exception {
    JsonNode first = registerAndLogin(uniqueUsername());
    String oldRefresh = first.get("refreshToken").asText();

    MvcResult rotated = refresh(oldRefresh);

    assertThat(rotated.getResponse().getStatus()).isEqualTo(200);
    JsonNode second = body(rotated);
    assertThat(second.get("refreshToken").asText()).isNotEqualTo(oldRefresh);
    assertThat(second.get("accessToken").asText()).isNotBlank();
    mvc.perform(get("/api/v1/me/ping").header(HttpHeaders.AUTHORIZATION, bearer(second)))
        .andExpect(status().isOk());
  }

  @Test
  void reusingARotatedRefreshTokenIs401AndRevokesEveryTokenOfTheUser() throws Exception {
    String username = uniqueUsername();
    register(username, PASSWORD);
    String stolen = login(username, PASSWORD).get("refreshToken").asText();
    String otherDevice = login(username, PASSWORD).get("refreshToken").asText();
    String rotated = body(refresh(stolen)).get("refreshToken").asText();

    MvcResult replay = refresh(stolen);

    assertThat(replay.getResponse().getStatus()).isEqualTo(401);
    assertThat(body(replay).get("code").asText()).isEqualTo("INVALID_REFRESH_TOKEN");
    // The revocation committed even though the request failed with 401.
    assertThat(refresh(rotated).getResponse().getStatus()).isEqualTo(401);
    assertThat(refresh(otherDevice).getResponse().getStatus()).isEqualTo(401);
    Integer live =
        jdbc.queryForObject(
            "SELECT count(*) FROM refresh_tokens t JOIN users u ON u.id = t.user_id"
                + " WHERE u.username = ? AND NOT t.revoked",
            Integer.class,
            username);
    assertThat(live).isZero();
  }

  @Test
  void anExpiredRefreshTokenIs401WithoutRevokingTheOthers() throws Exception {
    String username = uniqueUsername();
    register(username, PASSWORD);
    String expired = login(username, PASSWORD).get("refreshToken").asText();
    String valid = login(username, PASSWORD).get("refreshToken").asText();
    jdbc.update(
        "UPDATE refresh_tokens SET expires_at = now() - interval '1 minute' WHERE token_hash = ?",
        Hashing.sha256Hex(expired));

    assertThat(refresh(expired).getResponse().getStatus()).isEqualTo(401);

    assertThat(refresh(valid).getResponse().getStatus()).isEqualTo(200);
  }

  @Test
  void unknownRefreshTokensAre401() throws Exception {
    MvcResult result = refresh("this-token-was-never-issued");

    assertThat(result.getResponse().getStatus()).isEqualTo(401);
    assertThat(body(result).get("code").asText()).isEqualTo("INVALID_REFRESH_TOKEN");
  }

  @Test
  void onlyTheHashOfARefreshTokenIsStored() throws Exception {
    String refreshToken = registerAndLogin(uniqueUsername()).get("refreshToken").asText();

    Integer rawStored =
        jdbc.queryForObject(
            "SELECT count(*) FROM refresh_tokens WHERE token_hash = ?",
            Integer.class,
            refreshToken);
    Integer hashStored =
        jdbc.queryForObject(
            "SELECT count(*) FROM refresh_tokens WHERE token_hash = ?",
            Integer.class,
            Hashing.sha256Hex(refreshToken));

    assertThat(rawStored).isZero();
    assertThat(hashStored).isEqualTo(1);
  }

  // --- logout ---

  @Test
  void logoutRevokesTheRefreshTokenAndIsIdempotent() throws Exception {
    String refreshToken = registerAndLogin(uniqueUsername()).get("refreshToken").asText();

    assertThat(
            postJson("/api/v1/auth/logout", Map.of("refreshToken", refreshToken))
                .getResponse()
                .getStatus())
        .isEqualTo(204);
    assertThat(refresh(refreshToken).getResponse().getStatus()).isEqualTo(401);
    assertThat(
            postJson("/api/v1/auth/logout", Map.of("refreshToken", refreshToken))
                .getResponse()
                .getStatus())
        .isEqualTo(204);
    assertThat(
            postJson("/api/v1/auth/logout", Map.of("refreshToken", "never-issued"))
                .getResponse()
                .getStatus())
        .isEqualTo(204);
  }

  @Test
  void logoutOfOneSessionLeavesOtherSessionsAlone() throws Exception {
    String username = uniqueUsername();
    register(username, PASSWORD);
    String first = login(username, PASSWORD).get("refreshToken").asText();
    String second = login(username, PASSWORD).get("refreshToken").asText();

    postJson("/api/v1/auth/logout", Map.of("refreshToken", first));

    assertThat(refresh(second).getResponse().getStatus()).isEqualTo(200);
  }
}
