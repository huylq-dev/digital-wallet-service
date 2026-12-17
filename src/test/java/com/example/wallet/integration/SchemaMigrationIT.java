package com.example.wallet.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Checks the schema from V1 to V7 against a real Postgres. Each test rolls back, so rows inserted
 * here never leak into other integration tests.
 */
@Transactional
class SchemaMigrationIT extends AbstractIntegrationTest {

  @Autowired JdbcTemplate jdbc;

  @Test
  void allMigrationsAreApplied() {
    List<String> versions =
        jdbc.queryForList(
            "SELECT version FROM flyway_schema_history WHERE success AND version IS NOT NULL ORDER BY installed_rank",
            String.class);

    assertThat(versions).containsExactly("1", "2", "3", "4", "5", "6", "7");
  }

  @Test
  void adminIsSeededWithoutAWallet() {
    Integer admins =
        jdbc.queryForObject(
            "SELECT count(*) FROM users WHERE username = 'admin' AND role = 'ADMIN'",
            Integer.class);
    Integer wallets =
        jdbc.queryForObject(
            "SELECT count(*) FROM wallets w JOIN users u ON u.id = w.user_id WHERE u.username = 'admin'",
            Integer.class);

    assertThat(admins).isEqualTo(1);
    assertThat(wallets).isZero();
  }

  @Test
  void seededAdminHashIsNotAUsablePassword() {
    // Until the application sets the real hash at startup, no BCrypt hash is stored in git.
    String hash =
        jdbc.queryForObject(
            "SELECT password_hash FROM users WHERE username = 'admin'", String.class);

    assertThat(hash).doesNotStartWith("$2");
  }

  @Test
  void usernameMustBeUniqueAndLowerCase() {
    insertUser("alice");

    assertThatThrownBy(() -> insertUser("alice"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void upperCaseUsernameIsRejected() {
    assertThatThrownBy(() -> insertUser("Bob")).isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void walletBalanceCannotGoNegative() {
    long userId = insertUser("carol");
    insertWallet(userId, "1000000001");

    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE wallets SET balance = ? WHERE user_id = ?",
                    new BigDecimal("-0.01"),
                    userId))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void accountNumberMustBeTenDigits() {
    long userId = insertUser("dave");

    assertThatThrownBy(() -> insertWallet(userId, "12345"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void aUserHasAtMostOneWallet() {
    long userId = insertUser("erin");
    insertWallet(userId, "1000000002");

    assertThatThrownBy(() -> insertWallet(userId, "1000000003"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void sameIdempotencyKeyForSameUserIsRejected() {
    long userId = insertUser("frank");
    insertTopUp(userId, "key-1", "TX-1");

    assertThatThrownBy(() -> insertTopUp(userId, "key-1", "TX-2"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void sameIdempotencyKeyForDifferentUsersIsAllowed() {
    long first = insertUser("grace");
    long second = insertUser("heidi");

    insertTopUp(first, "shared-key", "TX-3");
    insertTopUp(second, "shared-key", "TX-4");

    Integer rows =
        jdbc.queryForObject(
            "SELECT count(*) FROM transactions WHERE idempotency_key = 'shared-key'",
            Integer.class);
    assertThat(rows).isEqualTo(2);
  }

  @Test
  void transferWithoutSenderIsRejected() {
    long userId = insertUser("ivan");

    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
                    INSERT INTO transactions (transaction_no, initiated_by, idempotency_key, payload_hash,
                      type, receiver_acc_no, amount, status, submitted_at, executed_at)
                    VALUES ('TX-5', ?, 'k', 'h', 'TRANSFER', '1000000009', 10, 'SUCCESS', now(), now())
                    """,
                    userId))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void failedTransactionNeedsAReason() {
    long userId = insertUser("judy");

    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
                    INSERT INTO transactions (transaction_no, initiated_by, idempotency_key, payload_hash,
                      type, sender_acc_no, receiver_acc_no, amount, status, submitted_at, executed_at)
                    VALUES ('TX-6', ?, 'k', 'h', 'TRANSFER', '1000000008', '1000000009', 10, 'FAILED', now(), now())
                    """,
                    userId))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void amountMustBePositive() {
    long userId = insertUser("karl");

    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
                    INSERT INTO transactions (transaction_no, initiated_by, idempotency_key, payload_hash,
                      type, receiver_acc_no, amount, status, submitted_at, executed_at)
                    VALUES ('TX-7', ?, 'k', 'h', 'TOPUP', '1000000009', 0, 'SUCCESS', now(), now())
                    """,
                    userId))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void outboxEventNeedsAnExistingTransaction() {
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "INSERT INTO outbox_event (event_id, transaction_id, payload) VALUES (?, ?, '{}'::jsonb)",
                    UUID.randomUUID(),
                    -1L))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void adminAuditLogRowsCannotBeUpdated() {
    insertAuditRow();

    assertThatThrownBy(() -> jdbc.update("UPDATE admin_audit_log SET new_value = 'x'"))
        .hasMessageContaining("append-only");
  }

  @Test
  void adminAuditLogRowsCannotBeDeleted() {
    insertAuditRow();

    assertThatThrownBy(() -> jdbc.update("DELETE FROM admin_audit_log"))
        .hasMessageContaining("append-only");
  }

  @Test
  void adminAuditLogCannotBeTruncated() {
    assertThatThrownBy(() -> jdbc.execute("TRUNCATE admin_audit_log"))
        .hasMessageContaining("append-only");
  }

  private long insertUser(String username) {
    return jdbc.queryForObject(
        "INSERT INTO users (username, password_hash, role) VALUES (?, 'x', 'USER') RETURNING id",
        Long.class,
        username);
  }

  private void insertWallet(long userId, String accountNo) {
    jdbc.update(
        "INSERT INTO wallets (account_no, user_id, daily_limit) VALUES (?, ?, 50000000)",
        accountNo,
        userId);
  }

  private void insertTopUp(long userId, String key, String transactionNo) {
    jdbc.update(
        """
        INSERT INTO transactions (transaction_no, initiated_by, idempotency_key, payload_hash,
          type, receiver_acc_no, amount, status, submitted_at, executed_at)
        VALUES (?, ?, ?, 'h', 'TOPUP', '1000000009', 10, 'SUCCESS', now(), now())
        """,
        transactionNo,
        userId,
        key);
  }

  private void insertAuditRow() {
    Long adminId = jdbc.queryForObject("SELECT id FROM users WHERE username = 'admin'", Long.class);
    jdbc.update(
        "INSERT INTO admin_audit_log (admin_user_id, action, target_account_no, old_value, new_value)"
            + " VALUES (?, 'WALLET_LOCKED', '1000000009', 'ACTIVE', 'LOCKED')",
        adminId);
  }
}
