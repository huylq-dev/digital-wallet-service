package com.example.wallet.wallet.service;

import java.security.SecureRandom;
import org.springframework.stereotype.Component;

/** Produces random 10-digit account numbers. Uniqueness is checked by the caller. */
@Component
public class AccountNumberGenerator {

  private static final int LENGTH = 10;

  private final SecureRandom random = new SecureRandom();

  public String next() {
    StringBuilder digits = new StringBuilder(LENGTH);
    for (int i = 0; i < LENGTH; i++) {
      digits.append(random.nextInt(10));
    }
    return digits.toString();
  }
}
