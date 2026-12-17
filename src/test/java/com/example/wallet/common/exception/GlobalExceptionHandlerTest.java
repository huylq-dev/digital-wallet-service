package com.example.wallet.common.exception;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.wallet.common.web.CorrelationIdFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

class GlobalExceptionHandlerTest {

  record Body(@NotBlank String name) {}

  @RestController
  static class ThrowingController {
    @GetMapping("/business")
    String business() {
      throw new BusinessException(ErrorCode.WALLET_LOCKED);
    }

    @GetMapping("/forbidden")
    String forbidden() {
      throw new AccessDeniedException("secret internals");
    }

    @GetMapping("/boom")
    String boom() {
      throw new IllegalStateException("jdbc:postgresql://secret-host/db password=hunter2");
    }

    @PostMapping("/validate")
    String validate(@Valid @RequestBody Body body) {
      return body.name();
    }
  }

  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(new ThrowingController())
          .setControllerAdvice(new GlobalExceptionHandler())
          .addFilters(new CorrelationIdFilter())
          .build();

  @Test
  void businessExceptionUsesItsCodeAndStatus() throws Exception {
    mvc.perform(get("/business"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("WALLET_LOCKED"))
        .andExpect(jsonPath("$.status").value(422));
  }

  @Test
  void accessDeniedIs403WithStableCode() throws Exception {
    mvc.perform(get("/forbidden"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"))
        .andExpect(content().string(not(containsString("secret internals"))));
  }

  @Test
  void unexpectedErrorsAreGenericAndLeakNothing() throws Exception {
    mvc.perform(get("/boom"))
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
        .andExpect(content().string(not(containsString("hunter2"))))
        .andExpect(content().string(not(containsString("IllegalStateException"))))
        .andExpect(content().string(not(containsString("at com.example"))));
  }

  @Test
  void validationFailureIs400WithFieldErrors() throws Exception {
    mvc.perform(
            post("/validate").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.errors[0]").value(containsString("name")));
  }

  @Test
  void malformedJsonIs400() throws Exception {
    mvc.perform(post("/validate").contentType(MediaType.APPLICATION_JSON).content("{not json"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
  }

  @Test
  void unknownRouteGetsACodeToo() throws Exception {
    mvc.perform(get("/nope"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }

  @Test
  void responsesCarryTheCorrelationId() throws Exception {
    mvc.perform(get("/business").header(CorrelationIdFilter.HEADER, "req-42"))
        .andExpect(header().string(CorrelationIdFilter.HEADER, "req-42"))
        .andExpect(jsonPath("$.correlationId").value("req-42"));
  }
}
