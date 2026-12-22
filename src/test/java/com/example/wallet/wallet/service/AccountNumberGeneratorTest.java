package com.example.wallet.wallet.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AccountNumberGeneratorTest {

  @Test
  void numbersAreExactlyTenDigits() {
    AccountNumberGenerator generator = new AccountNumberGenerator();

    for (int i = 0; i < 1_000; i++) {
      assertThat(generator.next()).matches("[0-9]{10}");
    }
  }

  @Test
  void numbersVary() {
    AccountNumberGenerator generator = new AccountNumberGenerator();

    assertThat(java.util.stream.Stream.generate(generator::next).limit(50).distinct().count())
        .isGreaterThan(40);
  }
}
