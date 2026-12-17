package com.example.wallet.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

/** Parallel registrations of one username: the unique constraint lets exactly one through. */
class ParallelRegistrationIT extends AbstractIntegrationTest {

  private static final int THREADS = 8;

  @Test
  void exactlyOneOfManyParallelRegistrationsWins() throws Exception {
    String username = uniqueUsername();
    ExecutorService pool = Executors.newFixedThreadPool(THREADS);
    CountDownLatch ready = new CountDownLatch(THREADS);
    CountDownLatch go = new CountDownLatch(1);
    List<Future<Integer>> results = new ArrayList<>();
    try {
      for (int i = 0; i < THREADS; i++) {
        results.add(
            pool.submit(
                () -> {
                  ready.countDown();
                  go.await();
                  return postJson(
                          "/api/v1/auth/register",
                          Map.of("username", username, "password", PASSWORD))
                      .getResponse()
                      .getStatus();
                }));
      }
      ready.await();
      go.countDown();

      List<Integer> statuses = new ArrayList<>();
      for (Future<Integer> result : results) {
        statuses.add(result.get());
      }

      assertThat(statuses).filteredOn(s -> s == 201).hasSize(1);
      assertThat(statuses).filteredOn(s -> s == 409).hasSize(THREADS - 1);
    } finally {
      pool.shutdownNow();
    }

    Integer users =
        jdbc.queryForObject(
            "SELECT count(*) FROM users WHERE username = ?", Integer.class, username);
    Integer wallets =
        jdbc.queryForObject(
            "SELECT count(*) FROM wallets w JOIN users u ON u.id = w.user_id WHERE u.username = ?",
            Integer.class,
            username);
    assertThat(users).isEqualTo(1);
    assertThat(wallets).isEqualTo(1);
  }
}
