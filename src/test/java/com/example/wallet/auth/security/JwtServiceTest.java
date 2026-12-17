package com.example.wallet.auth.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.wallet.auth.domain.Role;
import com.example.wallet.config.JwtConfig;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidationException;

class JwtServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-18T01:00:00Z");
  private static final String SECRET = "unit-test-secret-that-is-long-enough-1234";

  private final JwtProperties properties =
      new JwtProperties(SECRET, "wallet-service", Duration.ofMinutes(15), Duration.ofDays(7));
  private final JwtConfig config = new JwtConfig();

  private JwtService serviceAt(Instant instant) {
    return new JwtService(
        config.jwtEncoder(properties), properties, Clock.fixed(instant, ZoneId.of("UTC")));
  }

  private JwtDecoder decoderAt(Instant instant) {
    return config.jwtDecoder(properties, Clock.fixed(instant, ZoneId.of("UTC")));
  }

  @Test
  void tokenCarriesIdentityRoleAndAFifteenMinuteLifetime() {
    JwtService.AccessToken token = serviceAt(NOW).issueAccessToken(42L, "alice", Role.USER);

    Jwt jwt = decoderAt(NOW).decode(token.value());

    assertThat(jwt.getSubject()).isEqualTo("42");
    assertThat(jwt.<String>getClaim("username")).isEqualTo("alice");
    assertThat(jwt.<String>getClaim("role")).isEqualTo("USER");
    assertThat(jwt.getClaimAsString("iss")).isEqualTo("wallet-service");
    assertThat(jwt.getIssuedAt()).isEqualTo(NOW);
    assertThat(jwt.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
    assertThat(token.expiresInSeconds()).isEqualTo(900);
    assertThat(jwt.getHeaders().get("alg")).isEqualTo("HS256");
  }

  @Test
  void tokenStopsWorkingWhenItExpires() {
    String token = serviceAt(NOW).issueAccessToken(42L, "alice", Role.USER).value();

    assertThat(decoderAt(NOW.plus(Duration.ofMinutes(14))).decode(token)).isNotNull();
    assertThatThrownBy(
            () -> decoderAt(NOW.plus(Duration.ofMinutes(15)).plusSeconds(1)).decode(token))
        .isInstanceOf(JwtValidationException.class);
  }

  @Test
  void tokenSignedWithAnotherSecretIsRejected() {
    JwtProperties other =
        new JwtProperties(
            "another-secret-that-is-also-long-enough-99",
            "wallet-service",
            Duration.ofMinutes(15),
            Duration.ofDays(7));
    String forged =
        new JwtService(config.jwtEncoder(other), other, Clock.fixed(NOW, ZoneId.of("UTC")))
            .issueAccessToken(1L, "admin", Role.ADMIN)
            .value();

    assertThatThrownBy(() -> decoderAt(NOW).decode(forged))
        .isInstanceOf(org.springframework.security.oauth2.jwt.BadJwtException.class);
  }

  @Test
  void tokenFromAnotherIssuerIsRejected() {
    JwtProperties other =
        new JwtProperties(SECRET, "someone-else", Duration.ofMinutes(15), Duration.ofDays(7));
    String token =
        new JwtService(config.jwtEncoder(other), other, Clock.fixed(NOW, ZoneId.of("UTC")))
            .issueAccessToken(1L, "alice", Role.USER)
            .value();

    assertThatThrownBy(() -> decoderAt(NOW).decode(token))
        .isInstanceOf(JwtValidationException.class);
  }

  @Test
  void everyTokenGetsItsOwnId() {
    JwtService service = serviceAt(NOW);

    String first =
        decoderAt(NOW).decode(service.issueAccessToken(1L, "a", Role.USER).value()).getId();
    String second =
        decoderAt(NOW).decode(service.issueAccessToken(1L, "a", Role.USER).value()).getId();

    assertThat(first).isNotEqualTo(second);
  }
}
