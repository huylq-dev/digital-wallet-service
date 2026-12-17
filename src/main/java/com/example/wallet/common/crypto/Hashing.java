package com.example.wallet.common.crypto;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** One-way hashing helpers. */
public final class Hashing {

  private Hashing() {}

  /** SHA-256 of the UTF-8 bytes of {@code input}, as 64 lower-case hex characters. */
  public static String sha256Hex(String input) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      return HexFormat.of().formatHex(digest.digest(input.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      // Every Java platform must provide SHA-256, so this cannot happen.
      throw new IllegalStateException("SHA-256 is not available", e);
    }
  }
}
