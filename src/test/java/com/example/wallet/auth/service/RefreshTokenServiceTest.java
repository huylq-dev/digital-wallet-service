package com.example.wallet.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.wallet.auth.domain.RefreshToken;
import com.example.wallet.auth.repository.RefreshTokenRepository;
import com.example.wallet.auth.security.JwtProperties;
import com.example.wallet.common.crypto.Hashing;
import com.example.wallet.common.exception.BusinessException;
import com.example.wallet.common.exception.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.annotation.Transactional;

class RefreshTokenServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-18T01:00:00Z");
  private static final Clock CLOCK = Clock.fixed(NOW, ZoneId.of("UTC"));

  private final RefreshTokenRepository tokens = mock(RefreshTokenRepository.class);
  private final JwtProperties properties =
      new JwtProperties(
          "unit-test-secret-that-is-long-enough-1234",
          "wallet-service",
          Duration.ofMinutes(15),
          Duration.ofDays(7));
  private final RefreshTokenService service = new RefreshTokenService(tokens, properties, CLOCK);

  private static RefreshToken token(long userId, Instant expiresAt, boolean revoked) {
    RefreshToken token = new RefreshToken(userId, "hash", expiresAt, NOW);
    if (revoked) {
      token.revoke();
    }
    return token;
  }

  @Test
  void issuedTokenIsRandomAndOnlyItsHashIsStored() {
    String first = service.issue(5L);
    String second = service.issue(5L);

    assertThat(first).isNotEqualTo(second).hasSize(43); // 32 bytes, Base64url, no padding
    ArgumentCaptor<RefreshToken> saved = ArgumentCaptor.forClass(RefreshToken.class);
    verify(tokens, org.mockito.Mockito.times(2)).save(saved.capture());
    RefreshToken stored = saved.getAllValues().get(0);
    assertThat(stored.toString()).doesNotContain(first);
    assertThat(stored.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
    // The hash column holds sha256(raw), which is not the raw token.
    org.springframework.test.util.ReflectionTestUtils.getField(stored, "tokenHash");
    assertThat(org.springframework.test.util.ReflectionTestUtils.getField(stored, "tokenHash"))
        .isEqualTo(Hashing.sha256Hex(first))
        .isNotEqualTo(first);
  }

  @Test
  void rotatingRevokesTheOldTokenAndIssuesANewOne() {
    RefreshToken existing = token(5L, NOW.plusSeconds(60), false);
    when(tokens.findByTokenHash(Hashing.sha256Hex("old"))).thenReturn(Optional.of(existing));

    RefreshTokenService.Rotation rotation = service.rotate("old");

    assertThat(existing.isRevoked()).isTrue();
    assertThat(rotation.userId()).isEqualTo(5L);
    assertThat(rotation.newToken()).isNotBlank().isNotEqualTo("old");
    verify(tokens).save(any(RefreshToken.class));
    verify(tokens, never()).revokeAllForUser(any());
  }

  @Test
  void reusingARevokedTokenRevokesEverythingAndFails() {
    RefreshToken reused = token(5L, NOW.plusSeconds(60), true);
    when(tokens.findByTokenHash(Hashing.sha256Hex("stolen"))).thenReturn(Optional.of(reused));

    assertThatThrownBy(() -> service.rotate("stolen"))
        .isInstanceOfSatisfying(
            BusinessException.class,
            e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_REFRESH_TOKEN));
    verify(tokens).revokeAllForUser(5L);
    verify(tokens, never()).save(any());
  }

  @Test
  void anExpiredTokenFailsWithoutRevokingTheOthers() {
    RefreshToken expired = token(5L, NOW.minusSeconds(1), false);
    when(tokens.findByTokenHash(Hashing.sha256Hex("old"))).thenReturn(Optional.of(expired));

    assertThatThrownBy(() -> service.rotate("old")).isInstanceOf(BusinessException.class);
    verify(tokens, never()).revokeAllForUser(any());
    assertThat(expired.isRevoked()).isFalse();
  }

  @Test
  void anUnknownTokenFails() {
    when(tokens.findByTokenHash(any())).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.rotate("nope"))
        .isInstanceOfSatisfying(
            BusinessException.class,
            e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_REFRESH_TOKEN));
    verify(tokens, never()).revokeAllForUser(any());
  }

  @Test
  void revokeIgnoresUnknownTokens() {
    when(tokens.findByTokenHash(any())).thenReturn(Optional.empty());

    service.revoke("nope"); // must not throw
  }

  @Test
  void revokeMarksAKnownTokenRevoked() {
    RefreshToken existing = token(5L, NOW.plusSeconds(60), false);
    when(tokens.findByTokenHash(Hashing.sha256Hex("mine"))).thenReturn(Optional.of(existing));

    service.revoke("mine");

    assertThat(existing.isRevoked()).isTrue();
  }

  /**
   * The revoke-all after a reuse must commit even though a 401 is thrown. Losing this annotation
   * would silently turn reuse detection off; the integration test proves the behaviour end to end.
   */
  @Test
  void rotateDoesNotRollBackWhenItThrowsABusinessException() throws Exception {
    Transactional transactional =
        RefreshTokenService.class
            .getMethod("rotate", String.class)
            .getAnnotation(Transactional.class);

    assertThat(transactional.noRollbackFor()).contains(BusinessException.class);
  }
}
