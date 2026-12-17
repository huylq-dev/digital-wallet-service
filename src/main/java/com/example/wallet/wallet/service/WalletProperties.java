package com.example.wallet.wallet.service;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Wallet settings under {@code app.wallet}.
 *
 * @param defaultDailyLimit daily transfer limit of a newly created wallet (VND)
 */
@ConfigurationProperties(prefix = "app.wallet")
public record WalletProperties(@DefaultValue("50000000") BigDecimal defaultDailyLimit) {}
