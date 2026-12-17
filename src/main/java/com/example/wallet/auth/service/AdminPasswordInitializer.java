package com.example.wallet.auth.service;

import com.example.wallet.auth.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Gives the seeded {@code admin} user a real password at startup.
 *
 * <p>The migration inserts the admin with a placeholder hash that no password can match, so no
 * credential lives in git. When {@code ADMIN_INITIAL_PASSWORD} is set, this replaces the
 * placeholder with its BCrypt hash. The update only matches while the placeholder is still there,
 * so it is atomic, safe to run on every start and on several instances, and it never overwrites a
 * password that was set (or changed) later.
 */
@Component
public class AdminPasswordInitializer implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(AdminPasswordInitializer.class);

  /** Value written by the V7 migration. It is not a valid BCrypt hash. */
  static final String UNUSABLE_HASH = "!unusable";

  static final String ADMIN_USERNAME = "admin";
  private static final int MIN_LENGTH = 8;

  private final UserRepository users;
  private final PasswordEncoder passwordEncoder;
  private final AdminProperties properties;

  public AdminPasswordInitializer(
      UserRepository users, PasswordEncoder passwordEncoder, AdminProperties properties) {
    this.users = users;
    this.passwordEncoder = passwordEncoder;
    this.properties = properties;
  }

  @Override
  public void run(ApplicationArguments args) {
    String password = properties.initialPassword();
    if (password == null || password.isBlank()) {
      log.warn("ADMIN_INITIAL_PASSWORD is not set; the admin user stays unusable until it is");
      return;
    }
    int bytes = password.getBytes(StandardCharsets.UTF_8).length;
    if (password.length() < MIN_LENGTH || bytes > AuthService.MAX_PASSWORD_BYTES) {
      // A bad value is a configuration mistake: stop instead of starting with a weak or cut-off
      // password.
      throw new IllegalStateException(
          "ADMIN_INITIAL_PASSWORD must be 8 characters or more and at most 72 bytes");
    }

    int updated =
        users.replacePlaceholderHash(
            ADMIN_USERNAME, UNUSABLE_HASH, passwordEncoder.encode(password));
    if (updated == 1) {
      log.info("Initial password set for the admin user");
    }
  }
}
