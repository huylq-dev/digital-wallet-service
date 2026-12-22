package com.example.wallet.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of {@code POST /auth/logout}: the refresh token to revoke. */
public record LogoutRequest(@NotBlank @Size(max = 200) String refreshToken) {

  /** Never prints the token. */
  @Override
  public String toString() {
    return "LogoutRequest[refreshToken=***]";
  }
}
