package com.example.wallet.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.util.unit.DataSize;

class RequestSizeLimitFilterTest {

  private final RequestSizeLimitFilter filter =
      new RequestSizeLimitFilter(
          new HttpLimitProperties(DataSize.ofBytes(10)),
          new ProblemDetailWriter(Jackson2ObjectMapperBuilder.json().build()));

  @Test
  void bodyWithinTheLimitPasses() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/x");
    request.setContent(new byte[10]);
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicBoolean reached = new AtomicBoolean();

    filter.doFilter(
        request,
        response,
        (req, res) -> {
          assertThat(req.getInputStream().readAllBytes()).hasSize(10);
          reached.set(true);
        });

    assertThat(reached).isTrue();
    assertThat(response.getStatus()).isEqualTo(200);
  }

  @Test
  void declaredLengthOverTheLimitIsRefusedBeforeReading() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/x");
    request.setContent(new byte[11]);
    MockHttpServletResponse response = new MockHttpServletResponse();
    MockFilterChain chain = new MockFilterChain();

    filter.doFilter(request, response, chain);

    assertThat(response.getStatus()).isEqualTo(413);
    assertThat(response.getContentType()).startsWith("application/problem+json");
    assertThat(response.getContentAsString()).contains("\"code\":\"PAYLOAD_TOO_LARGE\"");
    assertThat(chain.getRequest()).isNull();
  }

  @Test
  void chunkedBodyIsCountedWhileReading() {
    MockHttpServletRequest request =
        new MockHttpServletRequest("POST", "/x") {
          @Override
          public long getContentLengthLong() {
            return -1; // no declared length, like a chunked request
          }
        };
    request.setContent(new byte[11]);

    assertThatThrownBy(
            () ->
                filter.doFilter(
                    request,
                    new MockHttpServletResponse(),
                    (req, res) -> req.getInputStream().readAllBytes()))
        .isInstanceOf(PayloadTooLargeException.class);
  }

  @Test
  void readerIsLimitedToo() {
    MockHttpServletRequest request =
        new MockHttpServletRequest("POST", "/x") {
          @Override
          public long getContentLengthLong() {
            return -1;
          }
        };
    request.setContent(new byte[11]);

    assertThatThrownBy(
            () ->
                filter.doFilter(
                    request,
                    new MockHttpServletResponse(),
                    (req, res) -> {
                      try (var reader = req.getReader()) {
                        reader.transferTo(java.io.Writer.nullWriter());
                      }
                    }))
        .isInstanceOf(IOException.class);
  }
}
