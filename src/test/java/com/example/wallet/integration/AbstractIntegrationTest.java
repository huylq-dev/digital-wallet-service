package com.example.wallet.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Base class for integration tests. The three containers are started once per JVM and shared by
 * every subclass (the "singleton container" pattern), so adding test classes does not add startup
 * time. Needs Docker.
 *
 * <p>All subclasses share one Spring context, so they also share one database. Tests therefore use
 * fresh usernames instead of cleaning tables.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class AbstractIntegrationTest {

  /** Password of the seeded admin in the {@code test} profile. */
  protected static final String ADMIN_PASSWORD = "test-admin-password";

  protected static final String PASSWORD = "correct horse battery";

  @ServiceConnection
  static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

  @ServiceConnection
  static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3.13-management-alpine");

  static {
    POSTGRES.start();
    REDIS.start();
    RABBIT.start();
  }

  @Autowired protected MockMvc mvc;
  @Autowired protected ObjectMapper objectMapper;
  @Autowired protected JdbcTemplate jdbc;

  /** A username that has never been used: 13 characters, lower-case letters and digits. */
  protected static String uniqueUsername() {
    return "u" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
  }

  protected MvcResult postJson(String path, Object body) throws Exception {
    return mvc.perform(
            post(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
        .andReturn();
  }

  protected JsonNode body(MvcResult result) throws Exception {
    return objectMapper.readTree(result.getResponse().getContentAsString());
  }

  protected void register(String username, String password) throws Exception {
    mvc.perform(
            post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        Map.of("username", username, "password", password))))
        .andExpect(status().isCreated());
  }

  /** Logs in and returns the token response; fails the test unless the login succeeds. */
  protected JsonNode login(String username, String password) throws Exception {
    MvcResult result =
        postJson("/api/v1/auth/login", Map.of("username", username, "password", password));
    org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus()).isEqualTo(200);
    return body(result);
  }

  /** Registers a new user and logs in. */
  protected JsonNode registerAndLogin(String username) throws Exception {
    register(username, PASSWORD);
    return login(username, PASSWORD);
  }

  protected static String bearer(JsonNode tokens) {
    return "Bearer " + tokens.get("accessToken").asText();
  }
}
