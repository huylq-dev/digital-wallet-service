package com.example.wallet.wallet.repository;

import com.example.wallet.wallet.domain.Wallet;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WalletRepository extends JpaRepository<Wallet, Long> {

  boolean existsByAccountNo(String accountNo);

  Optional<Wallet> findByUserId(Long userId);
}
