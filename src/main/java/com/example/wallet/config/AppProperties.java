package com.example.wallet.config;

import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Application settings under the {@code app} prefix.
 *
 * @param timezone zone that defines "today" for the daily transfer limit
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(ZoneId timezone) {}
