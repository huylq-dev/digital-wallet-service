package com.example.wallet.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

/** Request size limit, CORS allow-list and default security headers. */
class HttpHardeningIT extends AbstractIntegrationTest {

  private static final String ALLOWED_ORIGIN = "http://allowed.example.test";
  private static final String OTHER_ORIGIN = "http://evil.example.test";

  // --- request size limit ---

  @Test
  void aBodyOverTheLimitIs413() throws Exception {
    Map<String, String> huge = Map.of("username", "a".repeat(20_000), "password", PASSWORD);

    MvcResult result = postJson("/api/v1/auth/register", huge);

    assertThat(result.getResponse().getStatus()).isEqualTo(413);
    assertThat(body(result).get("code").asText()).isEqualTo("PAYLOAD_TOO_LARGE");
  }

  @Test
  void theLimitAlsoAppliesToAnonymousRequestsOnProtectedPaths() throws Exception {
    MvcResult result =
        mvc.perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(
                        "/api/v1/transfers")
                    .contentType("application/json")
                    .content("x".repeat(20_000)))
            .andReturn();

    assertThat(result.getResponse().getStatus()).isEqualTo(413);
  }

  @Test
  void aBodyUnderTheLimitIsReadNormally() throws Exception {
    Map<String, String> big = Map.of("username", "a".repeat(10_000), "password", PASSWORD);

    MvcResult result = postJson("/api/v1/auth/register", big);

    assertThat(result.getResponse().getStatus()).isEqualTo(400); // too long a username, not 413
  }

  // --- CORS ---

  @Test
  void preflightFromAnAllowedOriginSucceeds() throws Exception {
    mvc.perform(
            options("/api/v1/auth/login")
                .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "content-type,idempotency-key"))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ALLOWED_ORIGIN))
        .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));
  }

  @Test
  void preflightFromAnotherOriginIsRefused() throws Exception {
    mvc.perform(
            options("/api/v1/auth/login")
                .header(HttpHeaders.ORIGIN, OTHER_ORIGIN)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
        .andExpect(status().isForbidden())
        .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
  }

  @Test
  void aRequestFromAnotherOriginGetsNoCorsHeaders() throws Exception {
    mvc.perform(get("/actuator/health").header(HttpHeaders.ORIGIN, OTHER_ORIGIN))
        .andExpect(status().isForbidden())
        .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
  }

  @Test
  void aRequestFromAnAllowedOriginGetsTheCorsHeader() throws Exception {
    mvc.perform(get("/actuator/health").header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ALLOWED_ORIGIN));
  }

  @Test
  void rateLimitHeadersAreExposedToBrowsers() throws Exception {
    mvc.perform(get("/actuator/health").header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN))
        .andExpect(
            header()
                .string(
                    HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, "Retry-After, X-Correlation-Id"));
  }

  // --- default security headers ---

  @Test
  void securityHeadersAreSet() throws Exception {
    mvc.perform(get("/actuator/health"))
        .andExpect(header().string("X-Content-Type-Options", "nosniff"))
        .andExpect(header().string("X-Frame-Options", "DENY"));
  }

  @Test
  void errorsCarryACorrelationIdInTheBodyAndTheHeader() throws Exception {
    mvc.perform(get("/api/v1/me/ping").header("X-Correlation-Id", "req-it-1"))
        .andExpect(status().isUnauthorized())
        .andExpect(header().string("X-Correlation-Id", "req-it-1"))
        .andExpect(jsonPath("$.correlationId").value("req-it-1"));
  }
}
