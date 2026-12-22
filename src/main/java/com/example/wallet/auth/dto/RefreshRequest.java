package com.example.wallet.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of {@code POST /auth/refresh}. */
public record RefreshRequest(@NotBlank @Size(max = 200) String refreshToken) {

  /** Never prints the token. */
  @Override
  public String toString() {
    return "RefreshRequest[refreshToken=***]";
  }
}
