package com.example.wallet.auth.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the seeded admin user, under {@code app.admin}.
 *
 * @param initialPassword password to set on the seeded admin at startup; from the {@code
 *     ADMIN_INITIAL_PASSWORD} environment variable. Empty leaves the admin unusable.
 */
@ConfigurationProperties(prefix = "app.admin")
public record AdminProperties(@DefaultValue("") String initialPassword) {

  /** Never prints the password. */
  @Override
  public String toString() {
    return "AdminProperties[initialPassword=***]";
  }
}
