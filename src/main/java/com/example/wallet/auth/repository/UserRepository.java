package com.example.wallet.auth.repository;

import com.example.wallet.auth.domain.User;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface UserRepository extends JpaRepository<User, Long> {

  Optional<User> findByUsername(String username);

  boolean existsByUsername(String username);

  /**
   * Replaces the placeholder hash of a user. Matches only while the placeholder is still in place,
   * so it is atomic and does nothing once a real password has been set.
   *
   * @return 1 if the hash was set, 0 if there was nothing to do
   */
  @Transactional
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "update User u set u.passwordHash = :hash"
          + " where u.username = :username and u.passwordHash = :placeholder")
  int replacePlaceholderHash(
      @Param("username") String username,
      @Param("placeholder") String placeholder,
      @Param("hash") String hash);
}
