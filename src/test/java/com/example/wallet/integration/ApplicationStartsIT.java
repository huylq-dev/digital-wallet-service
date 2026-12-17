package com.example.wallet.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

/** Boots the whole application against real Postgres, Redis and RabbitMQ. Needs Docker. */
class ApplicationStartsIT extends AbstractIntegrationTest {

  @Autowired TestRestTemplate rest;
  @Autowired JdbcTemplate jdbc;
  @Autowired Clock clock;

  @Test
  void readinessIsUpWithAllBackingServices() {
    ResponseEntity<String> response = rest.getForEntity("/actuator/health/readiness", String.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(response.getBody()).contains("UP");
  }

  @Test
  void flywayAppliedTheBaseline() {
    Integer applied =
        jdbc.queryForObject(
            "SELECT count(*) FROM flyway_schema_history WHERE version = '1' AND success",
            Integer.class);

    assertThat(applied).isEqualTo(1);
  }

  @Test
  void otherEndpointsRequireAuthentication() {
    ResponseEntity<String> response = rest.getForEntity("/api/v1/anything", String.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
  }

  @Test
  void clockUsesTheConfiguredBusinessTimezone() {
    assertThat(clock.getZone().getId()).isEqualTo("Asia/Ho_Chi_Minh");
  }
}
