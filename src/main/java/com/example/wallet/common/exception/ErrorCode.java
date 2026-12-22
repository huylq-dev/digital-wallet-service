package com.example.wallet.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Stable, machine-readable error codes returned in the {@code code} property of every {@code
 * ProblemDetail}. Clients may rely on these names; never rename one that has shipped.
 *
 * <p>Status mapping follows brief section 7.
 */
public enum ErrorCode {
  VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Request validation failed"),
  MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "Request is malformed"),
  UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "Authentication is required"),
  FORBIDDEN(HttpStatus.FORBIDDEN, "Access is denied"),
  NOT_FOUND(HttpStatus.NOT_FOUND, "Resource not found"),
  USERNAME_TAKEN(HttpStatus.CONFLICT, "Username is already taken"),
  INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Invalid username or password"),
  INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "Refresh token is invalid, expired or revoked"),
  PAYLOAD_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE, "Request body is too large"),
  REQUEST_IN_FLIGHT(HttpStatus.CONFLICT, "An identical request is still being processed"),
  IDEMPOTENCY_KEY_REUSED(
      HttpStatus.UNPROCESSABLE_ENTITY, "Idempotency key was used with a different request"),
  WALLET_LOCKED(HttpStatus.UNPROCESSABLE_ENTITY, "Wallet is locked"),
  INSUFFICIENT_BALANCE(HttpStatus.UNPROCESSABLE_ENTITY, "Insufficient balance"),
  DAILY_LIMIT_EXCEEDED(HttpStatus.UNPROCESSABLE_ENTITY, "Daily transfer limit exceeded"),
  RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "Too many requests"),
  INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error"),
  SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Service temporarily unavailable"),
  GATEWAY_TIMEOUT(HttpStatus.GATEWAY_TIMEOUT, "The request timed out");

  private final HttpStatus status;
  private final String title;

  ErrorCode(HttpStatus status, String title) {
    this.status = status;
    this.title = title;
  }

  public HttpStatus status() {
    return status;
  }

  public String title() {
    return title;
  }
}
