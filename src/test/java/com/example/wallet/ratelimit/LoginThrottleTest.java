package com.example.wallet.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.wallet.common.exception.RateLimitedException;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

class LoginThrottleTest {

  private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
  private final LoginThrottle throttle =
      new LoginThrottle(redis, new LoginThrottleProperties(5, Duration.ofMinutes(15)));

  private void redisReturns(long attempts, long remainingMillis) {
    when(redis.execute(any(RedisScript.class), anyList(), any(Object.class)))
        .thenReturn(List.of(attempts, remainingMillis));
  }

  @Test
  void fifthAttemptIsStillAllowed() {
    redisReturns(5, 800_000);

    assertThatCode(() -> throttle.registerAttempt("alice")).doesNotThrowAnyException();
  }

  @Test
  void sixthAttemptIsRejectedWithRetryAfter() {
    redisReturns(6, 123_400);

    assertThatThrownBy(() -> throttle.registerAttempt("alice"))
        .isInstanceOfSatisfying(
            RateLimitedException.class, e -> assertThat(e.retryAfterSeconds()).isEqualTo(124));
  }

  @Test
  void redisOutageFailsOpen() {
    when(redis.execute(any(RedisScript.class), anyList(), any(Object.class)))
        .thenThrow(new RedisConnectionFailureException("down"));

    assertThatCode(() -> throttle.registerAttempt("alice")).doesNotThrowAnyException();
  }

  @Test
  void clearFailsOpenToo() {
    when(redis.delete(org.mockito.ArgumentMatchers.anyString()))
        .thenThrow(new RedisConnectionFailureException("down"));

    assertThatCode(() -> throttle.clear("alice")).doesNotThrowAnyException();
  }

  @Test
  void clearDeletesTheHashedKeyNotTheUsername() {
    throttle.clear("alice");

    org.mockito.ArgumentCaptor<String> key = org.mockito.ArgumentCaptor.forClass(String.class);
    verify(redis).delete(key.capture());
    assertThat(key.getValue()).startsWith("login:attempts:").doesNotContain("alice");
  }
}
