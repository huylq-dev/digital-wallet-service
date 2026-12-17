package com.example.wallet.auth.dto;

/**
 * Tokens returned by login and refresh.
 *
 * @param accessToken short-lived JWT, sent as {@code Authorization: Bearer ...}
 * @param refreshToken single-use token for getting a new pair
 * @param tokenType always {@code Bearer}
 * @param expiresIn lifetime of the access token in seconds
 */
public record TokenResponse(
    String accessToken, String refreshToken, String tokenType, long expiresIn) {

  public static TokenResponse bearer(String accessToken, String refreshToken, long expiresIn) {
    return new TokenResponse(accessToken, refreshToken, "Bearer", expiresIn);
  }

  /** Never prints the tokens. */
  @Override
  public String toString() {
    return "TokenResponse[tokenType=" + tokenType + ", expiresIn=" + expiresIn + ", tokens=***]";
  }
}
