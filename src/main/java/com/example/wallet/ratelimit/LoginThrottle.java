package com.example.wallet.ratelimit;

import com.example.wallet.common.crypto.Hashing;
import com.example.wallet.common.exception.RateLimitedException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/**
 * Limits login attempts per username (brief section 4 item 10): {@code maxAttempts} per window, so
 * with the defaults the 6th attempt within 15 minutes gets 429.
 *
 * <p>An attempt is counted <em>before</em> the password is checked, so parallel guesses cannot all
 * slip through. A successful login clears the counter. If Redis is unavailable the throttle fails
 * open: logins keep working, only the protection is lost.
 *
 * <p>The key is a hash of the username, so Redis keys stay short and a hostile username cannot
 * inject anything into a key.
 */
@Component
public class LoginThrottle {

  private static final Logger log = LoggerFactory.getLogger(LoginThrottle.class);
  private static final String KEY_PREFIX = "login:attempts:";

  private final StringRedisTemplate redis;
  private final LoginThrottleProperties properties;
  private final DefaultRedisScript<List> script;

  public LoginThrottle(StringRedisTemplate redis, LoginThrottleProperties properties) {
    this.redis = redis;
    this.properties = properties;
    this.script = new DefaultRedisScript<>();
    this.script.setLocation(new ClassPathResource("scripts/login_throttle.lua"));
    this.script.setResultType(List.class);
  }

  /**
   * Counts one attempt for the (already normalized) username.
   *
   * @throws RateLimitedException when the limit for the current window is exceeded
   */
  public void registerAttempt(String username) {
    List<?> result;
    try {
      result =
          redis.execute(
              script, List.of(key(username)), Long.toString(properties.window().toMillis()));
    } catch (DataAccessException e) {
      log.warn("Login throttle skipped, Redis is unavailable: {}", e.getClass().getSimpleName());
      return;
    }
    if (result == null || result.size() < 2) {
      return;
    }
    long attempts = ((Number) result.get(0)).longValue();
    long remainingMillis = ((Number) result.get(1)).longValue();
    if (attempts > properties.maxAttempts()) {
      throw new RateLimitedException((remainingMillis + 999) / 1000);
    }
  }

  /** Forgets the attempts of a username after a successful login. */
  public void clear(String username) {
    try {
      redis.delete(key(username));
    } catch (DataAccessException e) {
      log.warn(
          "Login throttle not cleared, Redis is unavailable: {}", e.getClass().getSimpleName());
    }
  }

  private static String key(String username) {
    return KEY_PREFIX + Hashing.sha256Hex(username);
  }
}
