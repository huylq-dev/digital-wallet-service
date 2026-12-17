package com.example.wallet.common.web;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * Limits on incoming HTTP requests, under the {@code app.http} prefix.
 *
 * @param maxBodySize largest request body accepted; bigger ones get 413
 */
@ConfigurationProperties(prefix = "app.http")
public record HttpLimitProperties(@DefaultValue("16KB") DataSize maxBodySize) {}
