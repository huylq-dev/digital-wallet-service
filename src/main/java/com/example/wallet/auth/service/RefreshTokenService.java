package com.example.wallet.auth.service;

import com.example.wallet.auth.domain.RefreshToken;
import com.example.wallet.auth.repository.RefreshTokenRepository;
import com.example.wallet.auth.security.JwtProperties;
import com.example.wallet.common.crypto.Hashing;
import com.example.wallet.common.exception.BusinessException;
import com.example.wallet.common.exception.ErrorCode;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Issues, rotates and revokes refresh tokens.
 *
 * <p>A token is 256 random bits, Base64url encoded. Only its SHA-256 hash is stored, so a database
 * leak does not leak usable tokens. Every token is single use: refreshing revokes it and issues a
 * new one. Presenting a revoked token again means it may have been stolen, so all of that user's
 * tokens are revoked.
 */
@Service
public class RefreshTokenService {

  private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);
  private static final int TOKEN_BYTES = 32;

  /**
   * @param userId owner of the rotated token
   * @param newToken the replacement token, shown to the client exactly once
   */
  public record Rotation(long userId, String newToken) {}

  private final RefreshTokenRepository tokens;
  private final JwtProperties properties;
  private final Clock clock;
  private final SecureRandom random = new SecureRandom();

  public RefreshTokenService(RefreshTokenRepository tokens, JwtProperties properties, Clock clock) {
    this.tokens = tokens;
    this.properties = properties;
    this.clock = clock;
  }

  /** Creates a token for the user and returns its raw value. */
  @Transactional
  public String issue(long userId) {
    byte[] bytes = new byte[TOKEN_BYTES];
    random.nextBytes(bytes);
    String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    Instant now = clock.instant();
    tokens.save(
        new RefreshToken(userId, Hashing.sha256Hex(raw), now.plus(properties.refreshTtl()), now));
    return raw;
  }

  /**
   * Replaces a valid token with a new one.
   *
   * <p>{@code noRollbackFor}: when a revoked token is reused we revoke the user's other tokens and
   * then throw 401. The revocation must still commit, so the exception must not roll it back.
   *
   * @throws BusinessException {@code INVALID_REFRESH_TOKEN} if the token is unknown, expired or
   *     revoked
   */
  @Transactional(noRollbackFor = BusinessException.class)
  public Rotation rotate(String rawToken) {
    RefreshToken existing =
        tokens
            .findByTokenHash(Hashing.sha256Hex(rawToken))
            .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN));

    if (existing.isRevoked()) {
      int revoked = tokens.revokeAllForUser(existing.getUserId());
      log.warn(
          "Revoked refresh token was reused; revoked {} live tokens of user {}",
          revoked,
          existing.getUserId());
      throw new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN);
    }
    if (!existing.getExpiresAt().isAfter(clock.instant())) {
      throw new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN);
    }

    existing.revoke();
    return new Rotation(existing.getUserId(), issue(existing.getUserId()));
  }

  /** Revokes a token. Unknown or already revoked tokens are ignored, so logout is idempotent. */
  @Transactional
  public void revoke(String rawToken) {
    tokens.findByTokenHash(Hashing.sha256Hex(rawToken)).ifPresent(RefreshToken::revoke);
  }
}
