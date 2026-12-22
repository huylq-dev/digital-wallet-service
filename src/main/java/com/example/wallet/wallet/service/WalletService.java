package com.example.wallet.wallet.service;

import com.example.wallet.common.logging.LogMasker;
import com.example.wallet.wallet.domain.Wallet;
import com.example.wallet.wallet.repository.WalletRepository;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WalletService {

  private static final Logger log = LoggerFactory.getLogger(WalletService.class);
  private static final int MAX_ACCOUNT_NUMBER_ATTEMPTS = 5;

  private final WalletRepository wallets;
  private final AccountNumberGenerator accountNumbers;
  private final WalletProperties properties;
  private final Clock clock;

  public WalletService(
      WalletRepository wallets,
      AccountNumberGenerator accountNumbers,
      WalletProperties properties,
      Clock clock) {
    this.wallets = wallets;
    this.accountNumbers = accountNumbers;
    this.properties = properties;
    this.clock = clock;
  }

  /**
   * Creates the ACTIVE wallet of a new user with a zero balance and the default daily limit. Joins
   * the caller's transaction, so if registration rolls back the wallet goes with it.
   */
  @Transactional
  public void createWalletForUser(long userId) {
    String accountNo = uniqueAccountNumber();
    wallets.save(new Wallet(userId, accountNo, properties.defaultDailyLimit(), clock.instant()));
    log.info("Wallet {} created for user {}", LogMasker.maskAccountNo(accountNo), userId);
  }

  private String uniqueAccountNumber() {
    for (int attempt = 0; attempt < MAX_ACCOUNT_NUMBER_ATTEMPTS; attempt++) {
      String candidate = accountNumbers.next();
      if (!wallets.existsByAccountNo(candidate)) {
        return candidate;
      }
    }
    throw new IllegalStateException("Could not find a free account number");
  }
}
