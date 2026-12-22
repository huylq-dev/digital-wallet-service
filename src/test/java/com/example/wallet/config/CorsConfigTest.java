package com.example.wallet.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.cors.CorsConfiguration;

class CorsConfigTest {

  private CorsConfiguration configFor(List<String> origins) {
    var source = new CorsConfig().corsConfigurationSource(new CorsProperties(origins));
    return source.getCorsConfiguration(new MockHttpServletRequest("GET", "/api/v1/anything"));
  }

  @Test
  void onlyListedOriginsAreAllowed() {
    CorsConfiguration config = configFor(List.of("https://app.example.com"));

    assertThat(config.checkOrigin("https://app.example.com")).isEqualTo("https://app.example.com");
    assertThat(config.checkOrigin("https://evil.example.com")).isNull();
  }

  @Test
  void emptyListAllowsNoOrigin() {
    CorsConfiguration config = configFor(List.of());

    assertThat(config.checkOrigin("https://app.example.com")).isNull();
  }

  @Test
  void credentialsAreNotAllowed() {
    assertThat(configFor(List.of("https://app.example.com")).getAllowCredentials()).isFalse();
  }

  @Test
  void idempotencyKeyHeaderIsAllowedAndRetryAfterIsExposed() {
    CorsConfiguration config = configFor(List.of("https://app.example.com"));

    assertThat(config.getAllowedHeaders()).contains("Idempotency-Key", "Authorization");
    assertThat(config.getExposedHeaders()).contains("Retry-After");
  }

  @Test
  void wildcardOriginsAreRefused() {
    assertThatThrownBy(() -> new CorsProperties(List.of("*")))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new CorsProperties(List.of("https://*.example.com")))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
