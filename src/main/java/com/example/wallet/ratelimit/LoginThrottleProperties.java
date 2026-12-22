package com.example.wallet.ratelimit;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Login throttling settings under {@code app.login-throttle}.
 *
 * @param maxAttempts attempts allowed per username in one window; the next one gets 429
 * @param window how long one counter lives
 */
@ConfigurationProperties(prefix = "app.login-throttle")
public record LoginThrottleProperties(
    @DefaultValue("5") int maxAttempts, @DefaultValue("15m") Duration window) {}
