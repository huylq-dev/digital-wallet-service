package com.example.wallet.auth.service;

import com.example.wallet.auth.domain.Role;
import com.example.wallet.auth.domain.User;
import com.example.wallet.auth.dto.LoginRequest;
import com.example.wallet.auth.dto.LogoutRequest;
import com.example.wallet.auth.dto.RefreshRequest;
import com.example.wallet.auth.dto.RegisterRequest;
import com.example.wallet.auth.dto.RegisterResponse;
import com.example.wallet.auth.dto.TokenResponse;
import com.example.wallet.auth.event.UserRegistered;
import com.example.wallet.auth.repository.UserRepository;
import com.example.wallet.auth.security.JwtService;
import com.example.wallet.common.exception.BusinessException;
import com.example.wallet.common.exception.ErrorCode;
import com.example.wallet.ratelimit.LoginThrottle;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Register, login, refresh and logout. Passwords and tokens are never logged. */
@Service
public class AuthService {

  private static final Logger log = LoggerFactory.getLogger(AuthService.class);

  /** BCrypt only looks at the first 72 bytes of a password. */
  static final int MAX_PASSWORD_BYTES = 72;

  private static final String USERNAME_CONSTRAINT = "uq_users_username";

  private final UserRepository users;
  private final PasswordEncoder passwordEncoder;
  private final JwtService jwtService;
  private final RefreshTokenService refreshTokens;
  private final LoginThrottle loginThrottle;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  /** Checked against when the username is unknown, so both failures cost about the same time. */
  private final String dummyHash;

  public AuthService(
      UserRepository users,
      PasswordEncoder passwordEncoder,
      JwtService jwtService,
      RefreshTokenService refreshTokens,
      LoginThrottle loginThrottle,
      ApplicationEventPublisher events,
      Clock clock) {
    this.users = users;
    this.passwordEncoder = passwordEncoder;
    this.jwtService = jwtService;
    this.refreshTokens = refreshTokens;
    this.loginThrottle = loginThrottle;
    this.events = events;
    this.clock = clock;
    this.dummyHash = passwordEncoder.encode("not-a-real-password");
  }

  /**
   * Creates a USER and publishes {@link UserRegistered}. The wallet is created by a listener in the
   * same transaction, so registration is all or nothing.
   */
  @Transactional
  public RegisterResponse register(RegisterRequest request) {
    String username = normalize(request.username());
    requirePasswordFitsBcrypt(request.password());
    if (users.existsByUsername(username)) {
      throw new BusinessException(ErrorCode.USERNAME_TAKEN);
    }

    User user;
    try {
      user =
          users.saveAndFlush(
              new User(
                  username,
                  passwordEncoder.encode(request.password()),
                  Role.USER,
                  clock.instant()));
    } catch (DataIntegrityViolationException e) {
      // Two parallel registrations of the same name both passed the check above; the unique
      // constraint is the real guard and exactly one wins.
      if (isUsernameConflict(e)) {
        throw new BusinessException(ErrorCode.USERNAME_TAKEN);
      }
      throw e;
    }

    events.publishEvent(new UserRegistered(user.getId(), user.getUsername()));
    log.info("User {} registered", user.getId());
    return new RegisterResponse(user.getId(), user.getUsername());
  }

  /**
   * Checks the credentials and returns a new token pair.
   *
   * @throws com.example.wallet.common.exception.RateLimitedException from the 6th attempt for a
   *     username within the window, whether or not the password is right
   * @throws BusinessException {@code INVALID_CREDENTIALS} for an unknown user or a wrong password
   */
  public TokenResponse login(LoginRequest request) {
    String username = normalize(request.username());
    loginThrottle.registerAttempt(username);

    User user = users.findByUsername(username).orElse(null);
    boolean knownHash = user != null && looksLikeBcrypt(user.getPasswordHash());
    String hashToCheck = knownHash ? user.getPasswordHash() : dummyHash;
    boolean passwordMatches =
        fitsBcrypt(request.password()) && passwordEncoder.matches(request.password(), hashToCheck);
    if (!knownHash || !passwordMatches) {
      throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
    }

    loginThrottle.clear(username);
    return issueTokens(user, refreshTokens.issue(user.getId()));
  }

  /** Swaps a valid refresh token for a new pair; the old token stops working. */
  public TokenResponse refresh(RefreshRequest request) {
    RefreshTokenService.Rotation rotation = refreshTokens.rotate(request.refreshToken());
    User user =
        users
            .findById(rotation.userId())
            .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN));
    return issueTokens(user, rotation.newToken());
  }

  /** Revokes the refresh token. Always succeeds, even for an unknown or already revoked token. */
  public void logout(LogoutRequest request) {
    refreshTokens.revoke(request.refreshToken());
  }

  private TokenResponse issueTokens(User user, String refreshToken) {
    JwtService.AccessToken access =
        jwtService.issueAccessToken(user.getId(), user.getUsername(), user.getRole());
    return TokenResponse.bearer(access.value(), refreshToken, access.expiresInSeconds());
  }

  /** Usernames are case-insensitive: trimmed and stored lower-case. */
  private static String normalize(String username) {
    return username.trim().toLowerCase(Locale.ROOT);
  }

  private static boolean fitsBcrypt(String password) {
    return password.getBytes(StandardCharsets.UTF_8).length <= MAX_PASSWORD_BYTES;
  }

  private static void requirePasswordFitsBcrypt(String password) {
    if (!fitsBcrypt(password)) {
      throw new BusinessException(
          ErrorCode.VALIDATION_FAILED, "Password must be at most 72 bytes in UTF-8");
    }
  }

  private static boolean looksLikeBcrypt(String hash) {
    return hash != null && hash.startsWith("$2");
  }

  private static boolean isUsernameConflict(DataIntegrityViolationException e) {
    Throwable cause = NestedExceptionUtils.getMostSpecificCause(e);
    return cause.getMessage() != null && cause.getMessage().contains(USERNAME_CONSTRAINT);
  }
}
