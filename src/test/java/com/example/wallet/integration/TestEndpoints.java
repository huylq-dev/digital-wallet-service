package com.example.wallet.integration;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints that exist only in tests, so role and token checks can be proven before the real user
 * and admin endpoints arrive in later phases. The paths sit under the same prefixes the security
 * rules use ({@code /api/v1/admin/**} needs ADMIN, anything else needs a token).
 */
@RestController
class TestEndpoints {

  @GetMapping("/api/v1/me/ping")
  String me(Authentication authentication) {
    return authentication.getName();
  }

  @GetMapping("/api/v1/admin/ping")
  String admin() {
    return "admin-ok";
  }
}
