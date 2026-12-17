package com.example.wallet.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

class CorrelationIdFilterTest {

  private static final AtomicReference<String> SEEN_IN_MDC = new AtomicReference<>();

  @RestController
  static class PingController {
    @GetMapping("/ping")
    String ping() {
      SEEN_IN_MDC.set(MDC.get(CorrelationIdFilter.MDC_KEY));
      return "pong";
    }
  }

  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(new PingController())
          .addFilters(new CorrelationIdFilter())
          .build();

  @Test
  void generatesAnIdWhenNoneIsSent() throws Exception {
    MockHttpServletResponse response = mvc.perform(get("/ping")).andReturn().getResponse();

    String id = response.getHeader(CorrelationIdFilter.HEADER);
    assertThat(id).isNotBlank();
    assertThat(SEEN_IN_MDC.get()).isEqualTo(id);
  }

  @Test
  void keepsASafeIdFromTheClient() throws Exception {
    MockHttpServletResponse response =
        mvc.perform(get("/ping").header(CorrelationIdFilter.HEADER, "abc-123_X.1"))
            .andReturn()
            .getResponse();

    assertThat(response.getHeader(CorrelationIdFilter.HEADER)).isEqualTo("abc-123_X.1");
  }

  @Test
  void replacesAnUnsafeIdToPreventLogInjection() throws Exception {
    MockHttpServletResponse response =
        mvc.perform(get("/ping").header(CorrelationIdFilter.HEADER, "bad id\nINFO forged"))
            .andReturn()
            .getResponse();

    assertThat(response.getHeader(CorrelationIdFilter.HEADER))
        .doesNotContain("\n", " ")
        .hasSize(36); // a generated UUID
  }

  @Test
  void clearsTheLoggingContextAfterTheRequest() throws Exception {
    mvc.perform(get("/ping"));

    assertThat(MDC.get(CorrelationIdFilter.MDC_KEY)).isNull();
  }
}
