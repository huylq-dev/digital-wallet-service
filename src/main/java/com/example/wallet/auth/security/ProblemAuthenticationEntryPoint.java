package com.example.wallet.auth.security;

import com.example.wallet.common.exception.ErrorCode;
import com.example.wallet.common.web.ProblemDetailWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/**
 * Answers a missing, malformed, expired or tampered token with 401 and the usual ProblemDetail
 * body. Security filters run before Spring MVC, so {@code GlobalExceptionHandler} never sees these.
 */
@Component
public class ProblemAuthenticationEntryPoint implements AuthenticationEntryPoint {

  private final ProblemDetailWriter writer;

  public ProblemAuthenticationEntryPoint(ProblemDetailWriter writer) {
    this.writer = writer;
  }

  @Override
  public void commence(
      HttpServletRequest request,
      HttpServletResponse response,
      AuthenticationException authException)
      throws IOException {
    response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
    writer.write(response, ErrorCode.UNAUTHORIZED);
  }
}
