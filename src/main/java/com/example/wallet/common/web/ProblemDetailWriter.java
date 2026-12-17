package com.example.wallet.common.web;

import com.example.wallet.common.exception.ErrorCode;
import com.example.wallet.common.exception.Problems;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;

/**
 * Writes an RFC 7807 error body from code that runs outside Spring MVC (servlet and security
 * filters), where {@code GlobalExceptionHandler} cannot reach. The body has the same shape as every
 * other error response.
 */
@Component
public class ProblemDetailWriter {

  private final ObjectMapper objectMapper;

  public ProblemDetailWriter(ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
  }

  public void write(HttpServletResponse response, ErrorCode code) throws IOException {
    ProblemDetail problem = Problems.of(code, code.title());
    response.setStatus(code.status().value());
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
    objectMapper.writeValue(response.getOutputStream(), problem);
  }
}
