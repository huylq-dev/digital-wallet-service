package com.example.wallet.common.logging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LogMaskerTest {

  @Test
  void keepsOnlyTheLastFourDigits() {
    assertThat(LogMasker.maskAccountNo("1234567890")).isEqualTo("******7890");
  }

  @Test
  void neverRevealsShortValues() {
    assertThat(LogMasker.maskAccountNo("1234")).isEqualTo("****");
    assertThat(LogMasker.maskAccountNo("12")).isEqualTo("****");
    assertThat(LogMasker.maskAccountNo("")).isEqualTo("****");
  }

  @Test
  void nullIsMaskedToo() {
    assertThat(LogMasker.maskAccountNo(null)).isEqualTo("****");
  }

  @Test
  void maskedValueDoesNotContainTheHiddenDigits() {
    assertThat(LogMasker.maskAccountNo("9876543210")).doesNotContain("987654");
  }
}
