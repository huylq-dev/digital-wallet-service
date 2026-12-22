package com.example.wallet.common.logging;

/**
 * Masks sensitive values before they reach a log line (brief section 12). Account numbers keep only
 * their last 4 characters. Passwords and tokens are never logged at all, so there is no helper for
 * them: do not pass them to a logger.
 */
public final class LogMasker {

  private static final int VISIBLE = 4;
  private static final String EMPTY = "****";

  private LogMasker() {}

  /**
   * {@code 1234567890} becomes {@code ******7890}. Short, empty or null values become {@code ****}.
   */
  public static String maskAccountNo(String accountNo) {
    if (accountNo == null || accountNo.length() <= VISIBLE) {
      return EMPTY;
    }
    int hidden = accountNo.length() - VISIBLE;
    return "*".repeat(hidden) + accountNo.substring(hidden);
  }
}
