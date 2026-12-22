package com.example.wallet.auth.security;

import com.example.wallet.auth.domain.Role;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

/**
 * Issues signed access tokens (HS256). The token carries the user id as {@code sub}, plus {@code
 * username} and {@code role}. Time comes from the injected {@link Clock}.
 */
@Component
public class JwtService {

  /** Claim holding the user's role; {@code SecurityConfig} turns it into a granted authority. */
  public static final String ROLE_CLAIM = "role";

  public static final String USERNAME_CLAIM = "username";

  /**
   * @param value the compact serialized token
   * @param expiresInSeconds seconds until it expires
   */
  public record AccessToken(String value, long expiresInSeconds) {}

  private final JwtEncoder encoder;
  private final JwtProperties properties;
  private final Clock clock;

  public JwtService(JwtEncoder encoder, JwtProperties properties, Clock clock) {
    this.encoder = encoder;
    this.properties = properties;
    this.clock = clock;
  }

  public AccessToken issueAccessToken(long userId, String username, Role role) {
    Instant now = clock.instant();
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer(properties.issuer())
            .subject(Long.toString(userId))
            .id(UUID.randomUUID().toString())
            .issuedAt(now)
            .expiresAt(now.plus(properties.accessTtl()))
            .claim(USERNAME_CLAIM, username)
            .claim(ROLE_CLAIM, role.name())
            .build();
    String token =
        encoder
            .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue();
    return new AccessToken(token, properties.accessTtl().toSeconds());
  }
}
