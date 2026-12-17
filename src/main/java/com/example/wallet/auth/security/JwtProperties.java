package com.example.wallet.auth.security;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * JWT settings under {@code app.jwt}. The secret comes from the {@code JWT_SECRET} environment
 * variable. HS256 needs at least 256 bits, so a shorter secret stops the application from starting.
 *
 * @param secret HMAC key, at least 32 bytes
 * @param issuer value of the {@code iss} claim, checked on every token
 * @param accessTtl lifetime of an access token
 * @param refreshTtl lifetime of a refresh token
 */
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(
    String secret,
    @DefaultValue("wallet-service") String issuer,
    @DefaultValue("15m") Duration accessTtl,
    @DefaultValue("7d") Duration refreshTtl) {

  static final int MIN_SECRET_BYTES = 32;

  public JwtProperties {
    if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
      throw new IllegalArgumentException(
          "app.jwt.secret (JWT_SECRET) must be at least " + MIN_SECRET_BYTES + " bytes");
    }
  }

  /** Never prints the secret. */
  @Override
  public String toString() {
    return "JwtProperties[issuer="
        + issuer
        + ", accessTtl="
        + accessTtl
        + ", refreshTtl="
        + refreshTtl
        + ", secret=***]";
  }
}
