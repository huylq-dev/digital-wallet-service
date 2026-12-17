package com.example.wallet.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code POST /auth/register}. The username is case-insensitive and stored lower-case.
 *
 * @param username 3 to 32 letters, digits, dots, underscores or hyphens
 * @param password 8 to 72 characters (72 is also BCrypt's limit in bytes, checked by the service)
 */
public record RegisterRequest(
    @NotBlank @Size(min = 3, max = 32) @Pattern(regexp = "[A-Za-z0-9._-]+") String username,
    @NotBlank @Size(min = 8, max = 72) String password) {

  /** Never prints the password. */
  @Override
  public String toString() {
    return "RegisterRequest[username=" + username + ", password=***]";
  }
}
