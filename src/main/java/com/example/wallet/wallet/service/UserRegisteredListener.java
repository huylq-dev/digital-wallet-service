package com.example.wallet.wallet.service;

import com.example.wallet.auth.event.UserRegistered;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Gives every newly registered user a wallet.
 *
 * <p>A plain {@link EventListener}, not a transactional one: it runs synchronously on the
 * registering thread, inside the registration transaction. If the wallet cannot be created the
 * whole registration rolls back, so there is never a user without a wallet.
 */
@Component
public class UserRegisteredListener {

  private final WalletService walletService;

  public UserRegisteredListener(WalletService walletService) {
    this.walletService = walletService;
  }

  @EventListener
  public void on(UserRegistered event) {
    walletService.createWalletForUser(event.userId());
  }
}
