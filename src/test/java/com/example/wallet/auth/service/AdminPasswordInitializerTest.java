package com.example.wallet.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.wallet.auth.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class AdminPasswordInitializerTest {

  private final UserRepository users = mock(UserRepository.class);
  private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);

  private AdminPasswordInitializer initializer(String password) {
    return new AdminPasswordInitializer(users, encoder, new AdminProperties(password));
  }

  @Test
  void aMissingPasswordLeavesTheAdminUnusableAndDoesNotFailStartup() {
    initializer("").run(new DefaultApplicationArguments());
    initializer("   ").run(new DefaultApplicationArguments());

    verifyNoInteractions(users);
  }

  @Test
  void aTooShortPasswordStopsStartup() {
    assertThatThrownBy(() -> initializer("short").run(new DefaultApplicationArguments()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageNotContaining("short");
    verifyNoInteractions(users);
  }

  @Test
  void aPasswordOver72BytesStopsStartup() {
    assertThatThrownBy(() -> initializer("é".repeat(40)).run(new DefaultApplicationArguments()))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void theBcryptHashReplacesOnlyThePlaceholder() {
    when(users.replacePlaceholderHash(anyString(), anyString(), anyString())).thenReturn(1);

    initializer("a-strong-password").run(new DefaultApplicationArguments());

    ArgumentCaptor<String> hash = ArgumentCaptor.forClass(String.class);
    verify(users).replacePlaceholderHash(eq("admin"), eq("!unusable"), hash.capture());
    assertThat(hash.getValue()).startsWith("$2").doesNotContain("a-strong-password");
    assertThat(encoder.matches("a-strong-password", hash.getValue())).isTrue();
  }

  @Test
  void anAlreadyInitializedAdminIsLeftAlone() {
    when(users.replacePlaceholderHash(anyString(), anyString(), any())).thenReturn(0);

    initializer("a-strong-password").run(new DefaultApplicationArguments()); // must not throw
  }
}
