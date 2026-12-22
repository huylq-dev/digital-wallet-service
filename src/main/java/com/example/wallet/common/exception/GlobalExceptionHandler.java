package com.example.wallet.common.exception;

import com.example.wallet.common.web.CorrelationIdFilter;
import com.example.wallet.common.web.PayloadTooLargeException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns every failure into an RFC 7807 {@link ProblemDetail} with a stable {@code code}. Responses
 * never contain stack traces, exception class names or entity internals.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  @ExceptionHandler(BusinessException.class)
  ResponseEntity<Object> handleBusiness(BusinessException ex, WebRequest request) {
    ErrorCode code = ex.errorCode();
    ProblemDetail body = problem(code, ex.getMessage());
    HttpHeaders headers = new HttpHeaders();
    if (ex instanceof RateLimitedException limited) {
      headers.set(HttpHeaders.RETRY_AFTER, Long.toString(limited.retryAfterSeconds()));
    }
    return handleExceptionInternal(ex, body, headers, code.status(), request);
  }

  @ExceptionHandler(AccessDeniedException.class)
  ResponseEntity<Object> handleAccessDenied(AccessDeniedException ex, WebRequest request) {
    ErrorCode code = ErrorCode.FORBIDDEN;
    return handleExceptionInternal(
        ex, problem(code, code.title()), new HttpHeaders(), code.status(), request);
  }

  @ExceptionHandler(AuthenticationException.class)
  ResponseEntity<Object> handleAuthentication(AuthenticationException ex, WebRequest request) {
    ErrorCode code = ErrorCode.UNAUTHORIZED;
    return handleExceptionInternal(
        ex, problem(code, code.title()), new HttpHeaders(), code.status(), request);
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<Object> handleUnexpected(Exception ex, WebRequest request) {
    // The stack trace goes to the log (with the correlation id), never to the client.
    log.error("Unhandled exception", ex);
    ErrorCode code = ErrorCode.INTERNAL_ERROR;
    return handleExceptionInternal(
        ex, problem(code, code.title()), new HttpHeaders(), code.status(), request);
  }

  @Override
  protected ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    ProblemDetail body = problem(ErrorCode.VALIDATION_FAILED, ErrorCode.VALIDATION_FAILED.title());
    List<String> fields =
        ex.getBindingResult().getFieldErrors().stream()
            .map(e -> e.getField() + ": " + e.getDefaultMessage())
            .toList();
    body.setProperty("errors", fields);
    return handleExceptionInternal(ex, body, headers, HttpStatus.BAD_REQUEST, request);
  }

  @Override
  protected ResponseEntity<Object> handleHttpMessageNotReadable(
      HttpMessageNotReadableException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    // The size limit filter aborts oversized chunked bodies while the message is being read.
    if (hasCause(ex, PayloadTooLargeException.class)) {
      ErrorCode code = ErrorCode.PAYLOAD_TOO_LARGE;
      return handleExceptionInternal(
          ex, problem(code, code.title()), headers, code.status(), request);
    }
    ProblemDetail body = problem(ErrorCode.MALFORMED_REQUEST, ErrorCode.MALFORMED_REQUEST.title());
    return handleExceptionInternal(ex, body, headers, HttpStatus.BAD_REQUEST, request);
  }

  private static boolean hasCause(Throwable throwable, Class<? extends Throwable> type) {
    for (Throwable t = throwable; t != null; t = t.getCause() == t ? null : t.getCause()) {
      if (type.isInstance(t)) {
        return true;
      }
    }
    return false;
  }

  /** Adds a code to problem details Spring builds itself (404 route, 405, 415 and so on). */
  @Override
  protected ResponseEntity<Object> handleExceptionInternal(
      Exception ex,
      Object body,
      HttpHeaders headers,
      HttpStatusCode statusCode,
      WebRequest request) {
    ResponseEntity<Object> response =
        super.handleExceptionInternal(ex, body, headers, statusCode, request);
    if (response != null && response.getBody() instanceof ProblemDetail detail) {
      if (detail.getProperties() == null || !detail.getProperties().containsKey("code")) {
        detail.setProperty("code", fallbackCode(statusCode).name());
      }
      String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
      if (correlationId != null) {
        detail.setProperty("correlationId", correlationId);
      }
    }
    return response;
  }

  private static ProblemDetail problem(ErrorCode code, String detail) {
    return Problems.of(code, detail);
  }

  private static ErrorCode fallbackCode(HttpStatusCode status) {
    return switch (status.value()) {
      case 400 -> ErrorCode.MALFORMED_REQUEST;
      case 401 -> ErrorCode.UNAUTHORIZED;
      case 403 -> ErrorCode.FORBIDDEN;
      case 404 -> ErrorCode.NOT_FOUND;
      case 503 -> ErrorCode.SERVICE_UNAVAILABLE;
      case 504 -> ErrorCode.GATEWAY_TIMEOUT;
      default -> status.is4xxClientError() ? ErrorCode.MALFORMED_REQUEST : ErrorCode.INTERNAL_ERROR;
    };
  }
}
