package com.example.wallet.wallet.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.wallet.wallet.domain.Wallet;
import com.example.wallet.wallet.domain.WalletStatus;
import com.example.wallet.wallet.repository.WalletRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class WalletServiceTest {

  private final WalletRepository wallets = mock(WalletRepository.class);
  private final AccountNumberGenerator generator = mock(AccountNumberGenerator.class);
  private final Clock clock = Clock.fixed(Instant.parse("2026-12-18T01:00:00Z"), ZoneId.of("UTC"));
  private final WalletService service =
      new WalletService(
          wallets, generator, new WalletProperties(new BigDecimal("50000000")), clock);

  @Test
  void newWalletIsActiveEmptyAndHasTheDefaultLimit() {
    when(generator.next()).thenReturn("1234567890");
    when(wallets.existsByAccountNo("1234567890")).thenReturn(false);

    service.createWalletForUser(7L);

    ArgumentCaptor<Wallet> saved = ArgumentCaptor.forClass(Wallet.class);
    verify(wallets).save(saved.capture());
    Wallet wallet = saved.getValue();
    assertThat(wallet.getUserId()).isEqualTo(7L);
    assertThat(wallet.getAccountNo()).isEqualTo("1234567890");
    assertThat(wallet.getStatus()).isEqualTo(WalletStatus.ACTIVE);
    assertThat(wallet.getBalance()).isEqualByComparingTo("0");
    assertThat(wallet.getDailyLimit()).isEqualByComparingTo("50000000");
  }

  @Test
  void takenAccountNumberIsSkipped() {
    when(generator.next()).thenReturn("1111111111", "2222222222");
    when(wallets.existsByAccountNo("1111111111")).thenReturn(true);
    when(wallets.existsByAccountNo("2222222222")).thenReturn(false);

    service.createWalletForUser(7L);

    ArgumentCaptor<Wallet> saved = ArgumentCaptor.forClass(Wallet.class);
    verify(wallets).save(saved.capture());
    assertThat(saved.getValue().getAccountNo()).isEqualTo("2222222222");
  }

  @Test
  void givesUpAfterFiveTakenNumbersAndSavesNothing() {
    when(generator.next()).thenReturn("1111111111");
    when(wallets.existsByAccountNo(anyString())).thenReturn(true);

    assertThatThrownBy(() -> service.createWalletForUser(7L))
        .isInstanceOf(IllegalStateException.class);
    verify(wallets, never()).save(any());
  }
}
