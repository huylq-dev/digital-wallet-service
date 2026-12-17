package com.example.wallet.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;

import com.example.wallet.wallet.service.WalletService;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MvcResult;

/** Registration is all or nothing: no wallet means no user. */
class RegistrationRollbackIT extends AbstractIntegrationTest {

  @MockitoSpyBean WalletService walletService;

  @Test
  void aFailingWalletCreationRollsTheUserBack() throws Exception {
    doThrow(new IllegalStateException("wallet store is down"))
        .when(walletService)
        .createWalletForUser(anyLong());
    String username = uniqueUsername();

    MvcResult result =
        postJson("/api/v1/auth/register", Map.of("username", username, "password", PASSWORD));

    assertThat(result.getResponse().getStatus()).isEqualTo(500);
    assertThat(body(result).get("code").asText()).isEqualTo("INTERNAL_ERROR");
    assertThat(result.getResponse().getContentAsString()).doesNotContain("wallet store is down");
    Integer users =
        jdbc.queryForObject(
            "SELECT count(*) FROM users WHERE username = ?", Integer.class, username);
    assertThat(users).isZero();
  }
}
