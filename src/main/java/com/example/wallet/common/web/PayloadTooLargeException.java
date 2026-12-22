package com.example.wallet.common.web;

import java.io.IOException;

/** Thrown while reading a request body that grew past the configured limit. */
public class PayloadTooLargeException extends IOException {

  public PayloadTooLargeException(long maxBytes) {
    super("Request body exceeds " + maxBytes + " bytes");
  }
}
