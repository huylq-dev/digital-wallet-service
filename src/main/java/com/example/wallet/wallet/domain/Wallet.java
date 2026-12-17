package com.example.wallet.wallet.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * A user's wallet. Money is {@link BigDecimal} stored as NUMERIC(19,2). The owner is a plain id,
 * not an association, so loading a wallet never drags in other tables. {@code version} is only a
 * safety net: balance changes are protected by pessimistic row locks (brief section 9).
 */
@Entity
@Table(name = "wallets")
public class Wallet {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "account_no", nullable = false, updatable = false, length = 10)
  private String accountNo;

  @Column(name = "user_id", nullable = false, updatable = false)
  private Long userId;

  @Column(nullable = false, precision = 19, scale = 2)
  private BigDecimal balance;

  @Column(name = "daily_limit", nullable = false, precision = 19, scale = 2)
  private BigDecimal dailyLimit;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 10)
  private WalletStatus status;

  @Version
  @Column(nullable = false)
  private long version;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected Wallet() {}

  /** A new ACTIVE wallet with a zero balance. */
  public Wallet(Long userId, String accountNo, BigDecimal dailyLimit, Instant now) {
    this.userId = userId;
    this.accountNo = accountNo;
    this.balance = BigDecimal.ZERO.setScale(2);
    this.dailyLimit = dailyLimit;
    this.status = WalletStatus.ACTIVE;
    this.createdAt = now;
    this.updatedAt = now;
  }

  public Long getId() {
    return id;
  }

  public String getAccountNo() {
    return accountNo;
  }

  public Long getUserId() {
    return userId;
  }

  public BigDecimal getBalance() {
    return balance;
  }

  public BigDecimal getDailyLimit() {
    return dailyLimit;
  }

  public WalletStatus getStatus() {
    return status;
  }
}
