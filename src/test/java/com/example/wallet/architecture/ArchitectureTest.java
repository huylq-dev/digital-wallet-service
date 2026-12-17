package com.example.wallet.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;

import com.tngtech.archunit.core.importer.ImportOption.DoNotIncludeTests;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Enforces the package and dependency rules of brief section 8 and the coding rules in CLAUDE.md.
 * Rules over packages that do not exist yet pass trivially (see archunit.properties) and start
 * biting as features are added. Do not weaken a rule to make a build pass.
 */
@AnalyzeClasses(packages = "com.example.wallet", importOptions = DoNotIncludeTests.class)
class ArchitectureTest {

  // --- Layers inside a feature: controller -> service -> repository, never skipping a layer ---

  @ArchTest
  static final ArchRule repositories_do_not_depend_on_upper_layers =
      noClasses()
          .that()
          .resideInAPackage("..repository..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("..service..", "..controller..");

  @ArchTest
  static final ArchRule services_do_not_depend_on_controllers =
      noClasses()
          .that()
          .resideInAPackage("..service..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("..controller..");

  @ArchTest
  static final ArchRule controllers_do_not_skip_the_service_layer =
      noClasses()
          .that()
          .resideInAPackage("..controller..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("..repository..");

  @ArchTest
  static final ArchRule entities_never_leave_the_service_layer =
      noClasses()
          .that()
          .resideInAPackage("..controller..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("..domain..");

  @ArchTest
  static final ArchRule dtos_are_records =
      classes().that().resideInAPackage("..dto..").should().beRecords();

  @ArchTest
  static final ArchRule repositories_are_spring_data_interfaces =
      classes().that().resideInAPackage("..repository..").should().beInterfaces();

  // --- Dependencies across features ---

  @ArchTest
  static final ArchRule wallet_does_not_depend_on_transaction_or_admin =
      noClasses()
          .that()
          .resideInAPackage("com.example.wallet.wallet..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("com.example.wallet.transaction..", "com.example.wallet.admin..");

  @ArchTest
  static final ArchRule auth_does_not_depend_on_other_features =
      noClasses()
          .that()
          .resideInAPackage("com.example.wallet.auth..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "com.example.wallet.wallet..",
              "com.example.wallet.transaction..",
              "com.example.wallet.admin..");

  @ArchTest
  static final ArchRule transaction_does_not_depend_on_admin =
      noClasses()
          .that()
          .resideInAPackage("com.example.wallet.transaction..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("com.example.wallet.admin..");

  @ArchTest
  static final ArchRule transaction_uses_wallet_service_not_wallet_repository =
      noClasses()
          .that()
          .resideInAPackage("com.example.wallet.transaction..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("com.example.wallet.wallet.repository..");

  // --- Who may talk to infrastructure (config holds the connection beans, brief section 8) ---

  @ArchTest
  static final ArchRule only_messaging_talks_to_rabbitmq =
      noClasses()
          .that()
          .resideOutsideOfPackages("com.example.wallet.messaging..", "com.example.wallet.config..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("org.springframework.amqp..", "com.rabbitmq..");

  @ArchTest
  static final ArchRule only_idempotency_ratelimit_and_wallet_cache_talk_to_redis =
      noClasses()
          .that()
          .resideOutsideOfPackages(
              "com.example.wallet.idempotency..",
              "com.example.wallet.ratelimit..",
              "com.example.wallet.wallet..",
              "com.example.wallet.config..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("org.springframework.data.redis..", "io.lettuce..");

  // --- Coding rules from CLAUDE.md ---

  @ArchTest
  static final ArchRule no_field_injection = noFields().should().beAnnotatedWith(Autowired.class);

  @ArchTest
  static final ArchRule no_static_mutable_state = fields().that().areStatic().should().beFinal();

  @ArchTest
  static final ArchRule time_comes_from_the_injected_clock =
      noClasses()
          .should()
          .callMethod(Instant.class, "now")
          .orShould()
          .callMethod(LocalDate.class, "now")
          .orShould()
          .callMethod(LocalDateTime.class, "now")
          .orShould()
          .callMethod(LocalTime.class, "now")
          .orShould()
          .callMethod(ZonedDateTime.class, "now")
          .orShould()
          .callMethod(OffsetDateTime.class, "now")
          .orShould()
          .callMethod(System.class, "currentTimeMillis");

  @ArchTest
  static final ArchRule no_double_or_float_fields_named_like_money =
      noFields()
          .that()
          .haveNameMatching("(?i).*(amount|balance|limit).*")
          .should()
          .haveRawType(double.class)
          .orShould()
          .haveRawType(float.class);
}
