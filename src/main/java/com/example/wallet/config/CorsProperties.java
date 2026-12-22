package com.example.wallet.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Browser origins allowed to call the API, under {@code app.cors}. An empty list allows no
 * cross-origin browser calls. A wildcard is refused at startup (brief section 5, hardening).
 *
 * @param allowedOrigins exact origins such as {@code https://app.example.com}
 */
@ConfigurationProperties(prefix = "app.cors")
public record CorsProperties(@DefaultValue List<String> allowedOrigins) {

  public CorsProperties {
    allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
    for (String origin : allowedOrigins) {
      if (origin.contains("*")) {
        throw new IllegalArgumentException(
            "app.cors.allowed-origins must list exact origins; wildcards are not allowed");
      }
    }
  }
}
