package com.example.wallet.common.exception;

import com.example.wallet.common.web.CorrelationIdFilter;
import org.slf4j.MDC;
import org.springframework.http.ProblemDetail;

/** Builds the RFC 7807 body every error response uses, so the shape is the same everywhere. */
public final class Problems {

  private Problems() {}

  /** A problem with the status, title and stable {@code code} of the given error code. */
  public static ProblemDetail of(ErrorCode code, String detail) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail);
    problem.setTitle(code.title());
    problem.setProperty("code", code.name());
    String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
    if (correlationId != null) {
      problem.setProperty("correlationId", correlationId);
    }
    return problem;
  }
}
