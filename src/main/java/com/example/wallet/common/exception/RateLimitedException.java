package com.example.wallet.common.exception;

/** A caller exceeded a limit. The response is 429 and carries a {@code Retry-After} header. */
public class RateLimitedException extends BusinessException {

  private final long retryAfterSeconds;

  public RateLimitedException(long retryAfterSeconds) {
    super(ErrorCode.RATE_LIMITED);
    this.retryAfterSeconds = Math.max(1, retryAfterSeconds);
  }

  public long retryAfterSeconds() {
    return retryAfterSeconds;
  }
}
