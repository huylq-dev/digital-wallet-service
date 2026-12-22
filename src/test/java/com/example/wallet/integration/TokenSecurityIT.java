package com.example.wallet.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.wallet.auth.security.JwtProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Protected endpoints behave: 401 without a valid token, 403 without the role, 200 otherwise.
 * Forged and tampered tokens are rejected.
 */
class TokenSecurityIT extends AbstractIntegrationTest {

  @Autowired JwtEncoder encoder;
  @Autowired JwtProperties properties;
  @Autowired Clock clock;

  private String token(
      JwtEncoder with, String issuer, Instant issuedAt, Instant expiresAt, String role) {
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer(issuer)
            .subject("1")
            .issuedAt(issuedAt)
            .expiresAt(expiresAt)
            .claim("username", "someone")
            .claim("role", role)
            .build();
    return with.encode(
            JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
        .getTokenValue();
  }

  private String validToken(String role) {
    Instant now = clock.instant();
    return token(encoder, properties.issuer(), now, now.plus(Duration.ofMinutes(5)), role);
  }

  private ResultActions callMe(String authorization) throws Exception {
    var request = get("/api/v1/me/ping");
    if (authorization != null) {
      request.header(HttpHeaders.AUTHORIZATION, authorization);
    }
    return mvc.perform(request);
  }

  private static void expectUnauthorized(ResultActions result) throws Exception {
    result
        .andExpect(status().isUnauthorized())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
        .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
  }

  // --- 401 ---

  @Test
  void noTokenIs401WithAProblemBody() throws Exception {
    expectUnauthorized(callMe(null));
  }

  @Test
  void garbageTokenIs401() throws Exception {
    expectUnauthorized(callMe("Bearer not-a-jwt"));
  }

  @Test
  void aRefreshTokenIsNotAnAccessToken() throws Exception {
    String refreshToken = registerAndLogin(uniqueUsername()).get("refreshToken").asText();

    expectUnauthorized(callMe("Bearer " + refreshToken));
  }

  @Test
  void anExpiredTokenIs401() throws Exception {
    Instant now = clock.instant();
    String expired =
        token(
            encoder,
            properties.issuer(),
            now.minus(Duration.ofHours(2)),
            now.minus(Duration.ofHours(1)),
            "USER");

    expectUnauthorized(callMe("Bearer " + expired));
  }

  @Test
  void aTokenFromAnotherIssuerIs401() throws Exception {
    Instant now = clock.instant();
    String foreign = token(encoder, "someone-else", now, now.plusSeconds(300), "USER");

    expectUnauthorized(callMe("Bearer " + foreign));
  }

  @Test
  void aTokenSignedWithAnotherSecretIs401() throws Exception {
    JwtEncoder attacker =
        new NimbusJwtEncoder(
            new ImmutableSecret<>(
                new SecretKeySpec(
                    "an-attackers-own-secret-of-enough-length".getBytes(StandardCharsets.UTF_8),
                    "HmacSHA256")));
    Instant now = clock.instant();
    String forged = token(attacker, properties.issuer(), now, now.plusSeconds(300), "ADMIN");

    expectUnauthorized(callMe("Bearer " + forged));
  }

  @Test
  void aTokenWithTheAlgorithmSetToNoneIs401() throws Exception {
    Base64.Encoder base64 = Base64.getUrlEncoder().withoutPadding();
    String header = base64.encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
    String payload =
        base64.encodeToString(
            ("{\"sub\":\"1\",\"role\":\"ADMIN\",\"iss\":\""
                    + properties.issuer()
                    + "\",\"exp\":"
                    + clock.instant().plusSeconds(300).getEpochSecond()
                    + "}")
                .getBytes(StandardCharsets.UTF_8));

    expectUnauthorized(callMe("Bearer " + header + "." + payload + "."));
  }

  @Test
  void aTamperedSignatureIs401() throws Exception {
    String valid = validToken("USER");
    char last = valid.charAt(valid.length() - 1);
    String tampered = valid.substring(0, valid.length() - 1) + (last == 'A' ? 'B' : 'A');

    expectUnauthorized(callMe("Bearer " + tampered));
  }

  @Test
  void aUserCannotPromoteThemselvesByEditingTheTokenPayload() throws Exception {
    String[] parts = validToken("USER").split("\\.");
    JsonNode claims = objectMapper.readTree(Base64.getUrlDecoder().decode(parts[1]));
    ((ObjectNode) claims).put("role", "ADMIN");
    String editedPayload =
        Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(objectMapper.writeValueAsBytes(claims));

    String forged = parts[0] + "." + editedPayload + "." + parts[2];

    mvc.perform(get("/api/v1/admin/ping").header(HttpHeaders.AUTHORIZATION, "Bearer " + forged))
        .andExpect(status().isUnauthorized());
  }

  // --- 403 and 200 ---

  @Test
  void aUserWithoutTheAdminRoleGets403OnAdminPaths() throws Exception {
    JsonNode tokens = registerAndLogin(uniqueUsername());

    mvc.perform(get("/api/v1/admin/ping").header(HttpHeaders.AUTHORIZATION, bearer(tokens)))
        .andExpect(status().isForbidden())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
  }

  @Test
  void anAdminGets200OnAdminPaths() throws Exception {
    JsonNode tokens = login("admin", ADMIN_PASSWORD);

    mvc.perform(get("/api/v1/admin/ping").header(HttpHeaders.AUTHORIZATION, bearer(tokens)))
        .andExpect(status().isOk())
        .andExpect(content().string("admin-ok"));
  }

  @Test
  void anonymousAdminRequestsAre401NotRedirectsOr403() throws Exception {
    expectUnauthorized(mvc.perform(get("/api/v1/admin/ping")));
  }

  @Test
  void aValidTokenOpensUserPaths() throws Exception {
    mvc.perform(
            get("/api/v1/me/ping")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + validToken("USER")))
        .andExpect(status().isOk());
  }

  @Test
  void healthStaysPublic() throws Exception {
    mvc.perform(get("/actuator/health")).andExpect(status().isOk());
  }

  @Test
  void errorBodiesNeverLeakInternals() throws Exception {
    String body = callMe("Bearer not-a-jwt").andReturn().getResponse().getContentAsString();

    assertThat(body).doesNotContain("Exception").doesNotContain("at com.").doesNotContain("Jwt");
  }
}
