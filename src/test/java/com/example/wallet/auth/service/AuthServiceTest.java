package com.example.wallet.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.wallet.auth.domain.Role;
import com.example.wallet.auth.domain.User;
import com.example.wallet.auth.dto.LoginRequest;
import com.example.wallet.auth.dto.RegisterRequest;
import com.example.wallet.auth.dto.TokenResponse;
import com.example.wallet.auth.event.UserRegistered;
import com.example.wallet.auth.repository.UserRepository;
import com.example.wallet.auth.security.JwtService;
import com.example.wallet.common.exception.BusinessException;
import com.example.wallet.common.exception.ErrorCode;
import com.example.wallet.common.exception.RateLimitedException;
import com.example.wallet.ratelimit.LoginThrottle;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

class AuthServiceTest {

  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-12-18T01:00:00Z"), ZoneId.of("UTC"));

  private final UserRepository users = mock(UserRepository.class);
  private final PasswordEncoder encoder = new BCryptPasswordEncoder(4); // cheap for tests
  private final JwtService jwtService = mock(JwtService.class);
  private final RefreshTokenService refreshTokens = mock(RefreshTokenService.class);
  private final LoginThrottle throttle = mock(LoginThrottle.class);
  private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
  private AuthService service;

  @BeforeEach
  void setUp() {
    service = new AuthService(users, encoder, jwtService, refreshTokens, throttle, events, CLOCK);
    when(jwtService.issueAccessToken(anyLong(), anyString(), any()))
        .thenReturn(new JwtService.AccessToken("access-token", 900));
    when(refreshTokens.issue(anyLong())).thenReturn("refresh-token");
  }

  private static long anyLong() {
    return org.mockito.ArgumentMatchers.anyLong();
  }

  private static User userWithId(long id, String username, String hash, Role role) {
    User user = new User(username, hash, role, CLOCK.instant());
    ReflectionTestUtils.setField(user, "id", id);
    return user;
  }

  // --- register ---

  @Test
  void registerStoresALowerCaseUsernameAndPublishesTheEvent() {
    when(users.existsByUsername("alice")).thenReturn(false);
    when(users.saveAndFlush(any(User.class)))
        .thenAnswer(
            call -> {
              User saved = call.getArgument(0);
              ReflectionTestUtils.setField(saved, "id", 42L);
              return saved;
            });

    var response = service.register(new RegisterRequest("  Alice ".trim(), "correct horse"));

    ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
    verify(users).saveAndFlush(saved.capture());
    assertThat(saved.getValue().getUsername()).isEqualTo("alice");
    assertThat(saved.getValue().getRole()).isEqualTo(Role.USER);
    assertThat(saved.getValue().getPasswordHash()).startsWith("$2").doesNotContain("correct");
    assertThat(response.userId()).isEqualTo(42L);
    verify(events).publishEvent(new UserRegistered(42L, "alice"));
  }

  @Test
  void registerRejectsATakenUsernameWithoutSaving() {
    when(users.existsByUsername("alice")).thenReturn(true);

    assertThatThrownBy(() -> service.register(new RegisterRequest("alice", "correct horse")))
        .isInstanceOfSatisfying(
            BusinessException.class,
            e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.USERNAME_TAKEN));
    verify(users, never()).saveAndFlush(any());
    verifyNoInteractions(events);
  }

  @Test
  void registerTurnsTheUniqueConstraintRaceIntoUsernameTaken() {
    when(users.existsByUsername("alice")).thenReturn(false);
    when(users.saveAndFlush(any(User.class)))
        .thenThrow(
            new DataIntegrityViolationException(
                "could not execute statement",
                new RuntimeException(
                    "duplicate key value violates unique constraint \"uq_users_username\"")));

    assertThatThrownBy(() -> service.register(new RegisterRequest("alice", "correct horse")))
        .isInstanceOfSatisfying(
            BusinessException.class,
            e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.USERNAME_TAKEN));
    verifyNoInteractions(events);
  }

  @Test
  void registerDoesNotHideOtherIntegrityErrors() {
    when(users.existsByUsername("alice")).thenReturn(false);
    when(users.saveAndFlush(any(User.class)))
        .thenThrow(new DataIntegrityViolationException("value too long"));

    assertThatThrownBy(() -> service.register(new RegisterRequest("alice", "correct horse")))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void registerRejectsAPasswordLongerThan72BytesEvenIfShortInCharacters() {
    String password = "é".repeat(40); // 40 characters, 80 bytes in UTF-8

    assertThatThrownBy(() -> service.register(new RegisterRequest("alice", password)))
        .isInstanceOfSatisfying(
            BusinessException.class,
            e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    verify(users, never()).saveAndFlush(any());
  }

  // --- login ---

  @Test
  void loginWithTheRightPasswordReturnsTokensAndClearsTheThrottle() {
    User user = userWithId(7, "alice", encoder.encode("correct horse"), Role.USER);
    when(users.findByUsername("alice")).thenReturn(Optional.of(user));

    TokenResponse tokens = service.login(new LoginRequest("Alice", "correct horse"));

    assertThat(tokens.accessToken()).isEqualTo("access-token");
    assertThat(tokens.refreshToken()).isEqualTo("refresh-token");
    assertThat(tokens.tokenType()).isEqualTo("Bearer");
    assertThat(tokens.expiresIn()).isEqualTo(900);
    verify(throttle).registerAttempt("alice");
    verify(throttle).clear("alice");
  }

  @Test
  void loginWithAWrongPasswordFailsAndKeepsTheThrottleCount() {
    User user = userWithId(7, "alice", encoder.encode("correct horse"), Role.USER);
    when(users.findByUsername("alice")).thenReturn(Optional.of(user));

    assertThatThrownBy(() -> service.login(new LoginRequest("alice", "wrong password")))
        .isInstanceOfSatisfying(
            BusinessException.class,
            e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS));
    verify(throttle, never()).clear(anyString());
    verify(refreshTokens, never()).issue(anyLong());
  }

  @Test
  void unknownUserGetsTheSameErrorAsAWrongPassword() {
    when(users.findByUsername("ghost")).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.login(new LoginRequest("ghost", "whatever pass")))
        .isInstanceOfSatisfying(
            BusinessException.class,
            e -> {
              assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS);
              assertThat(e.getMessage()).isEqualTo(ErrorCode.INVALID_CREDENTIALS.title());
            });
  }

  @Test
  void theSeededAdminPlaceholderHashCanNeverLogIn() {
    User admin = userWithId(1, "admin", "!unusable", Role.ADMIN);
    when(users.findByUsername("admin")).thenReturn(Optional.of(admin));

    assertThatThrownBy(() -> service.login(new LoginRequest("admin", "!unusable")))
        .isInstanceOfSatisfying(
            BusinessException.class,
            e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS));
  }

  @Test
  void theAttemptIsCountedBeforeAnythingElseIsChecked() {
    org.mockito.Mockito.doThrow(new RateLimitedException(60))
        .when(throttle)
        .registerAttempt("alice");

    assertThatThrownBy(() -> service.login(new LoginRequest("alice", "correct horse")))
        .isInstanceOf(RateLimitedException.class);
    verifyNoInteractions(users);
  }

  @Test
  void aPasswordOver72BytesIsRefusedWithoutAskingBcrypt() {
    User user = userWithId(7, "alice", encoder.encode("correct horse"), Role.USER);
    when(users.findByUsername("alice")).thenReturn(Optional.of(user));
    PasswordEncoder strict = mock(PasswordEncoder.class);
    when(strict.encode(anyString())).thenReturn("$2a$dummy");
    AuthService strictService =
        new AuthService(users, strict, jwtService, refreshTokens, throttle, events, CLOCK);

    assertThatThrownBy(() -> strictService.login(new LoginRequest("alice", "é".repeat(40))))
        .isInstanceOf(BusinessException.class);
    verify(strict, never()).matches(any(), anyString());
  }

  @Test
  void usernameLookupIsCaseInsensitive() {
    when(users.findByUsername(eq("alice"))).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.login(new LoginRequest("  ALICE ", "x".repeat(10))))
        .isInstanceOf(BusinessException.class);
    verify(throttle).registerAttempt("alice");
  }
}
