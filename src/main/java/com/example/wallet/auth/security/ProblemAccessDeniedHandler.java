package com.example.wallet.auth.security;

import com.example.wallet.common.exception.ErrorCode;
import com.example.wallet.common.web.ProblemDetailWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/** Answers an authenticated user without the needed role with 403 and the usual ProblemDetail. */
@Component
public class ProblemAccessDeniedHandler implements AccessDeniedHandler {

  private final ProblemDetailWriter writer;

  public ProblemAccessDeniedHandler(ProblemDetailWriter writer) {
    this.writer = writer;
  }

  @Override
  public void handle(
      HttpServletRequest request,
      HttpServletResponse response,
      AccessDeniedException accessDeniedException)
      throws IOException {
    writer.write(response, ErrorCode.FORBIDDEN);
  }
}
