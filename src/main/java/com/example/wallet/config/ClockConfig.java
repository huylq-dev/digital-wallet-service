package com.example.wallet.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Single source of time. Code must inject this {@link Clock} and never call {@code now()}. */
@Configuration
public class ClockConfig {

  @Bean
  Clock clock(AppProperties properties) {
    return Clock.system(properties.timezone());
  }
}
