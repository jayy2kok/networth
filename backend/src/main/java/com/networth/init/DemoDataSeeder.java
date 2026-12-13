package com.networth.init;

import com.networth.model.document.UserDocument;
import com.networth.repository.CasAutoKeyRepository;
import com.networth.repository.CasImportRateLimitRepository;
import com.networth.repository.FinancialProfileRepository;
import com.networth.repository.McpApiKeyRepository;
import com.networth.repository.MutualFundTransactionRepository;
import com.networth.repository.NewsArticleRepository;
import com.networth.repository.SnapshotRepository;
import com.networth.repository.UserRepository;
import com.networth.repository.ZerodhaCredentialRepository;
import com.networth.security.AuthConstants;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Resets and re-seeds the shared public demo account ({@link AuthConstants#DEMO_GOOGLE_ID}) on
 * every deployment, so anonymous visitors always start from the canonical §16 sample dataset. The
 * demo user's MongoDB id is preserved when present so already-issued demo JWTs stay valid across
 * redeploys.
 */
@Component
@Order(10)
@Slf4j
public class DemoDataSeeder implements ApplicationRunner {

  private final UserRepository userRepository;
  private final FinancialProfileRepository profileRepository;
  private final SnapshotRepository snapshotRepository;
  private final MutualFundTransactionRepository transactionRepository;
  private final NewsArticleRepository newsRepository;
  private final McpApiKeyRepository mcpApiKeyRepository;
  private final ZerodhaCredentialRepository zerodhaCredentialRepository;
  private final CasAutoKeyRepository casAutoKeyRepository;
  private final CasImportRateLimitRepository casImportRateLimitRepository;
  private final boolean demoEnabled;

  /** Creates the seeder with its repositories and the demo-mode switch. */
  public DemoDataSeeder(
      UserRepository userRepository,
      FinancialProfileRepository profileRepository,
      SnapshotRepository snapshotRepository,
      MutualFundTransactionRepository transactionRepository,
      NewsArticleRepository newsRepository,
      McpApiKeyRepository mcpApiKeyRepository,
      ZerodhaCredentialRepository zerodhaCredentialRepository,
      CasAutoKeyRepository casAutoKeyRepository,
      CasImportRateLimitRepository casImportRateLimitRepository,
      @Value("${app.auth.demo-enabled:true}") boolean demoEnabled) {
    this.userRepository = userRepository;
    this.profileRepository = profileRepository;
    this.snapshotRepository = snapshotRepository;
    this.transactionRepository = transactionRepository;
    this.newsRepository = newsRepository;
    this.mcpApiKeyRepository = mcpApiKeyRepository;
    this.zerodhaCredentialRepository = zerodhaCredentialRepository;
    this.casAutoKeyRepository = casAutoKeyRepository;
    this.casImportRateLimitRepository = casImportRateLimitRepository;
    this.demoEnabled = demoEnabled;
  }

  @Override
  public void run(ApplicationArguments args) {
    if (demoEnabled) {
      log.info("Demo mode enabled — resetting the public demo account to canonical sample data");
      resetDemoData();
    }
  }

  /** Returns the demo user, seeding the canonical dataset first when it does not exist yet. */
  public synchronized UserDocument ensureSeeded() {
    return userRepository
        .findByGoogleId(AuthConstants.DEMO_GOOGLE_ID)
        .orElseGet(
            () -> {
              resetDemoData();
              return userRepository
                  .findByGoogleId(AuthConstants.DEMO_GOOGLE_ID)
                  .orElseThrow(
                      () ->
                          new IllegalStateException(
                              "Demo account could not be created on demand"));
            });
  }

  /** Wipes every user-scoped record for the demo account and restores the canonical dataset. */
  public synchronized void resetDemoData() {
    UserDocument existing =
        userRepository.findByGoogleId(AuthConstants.DEMO_GOOGLE_ID).orElse(null);
    UserDocument demoUser;
    if (existing == null) {
      demoUser =
          userRepository.save(
              UserDocument.builder()
                  .googleId(AuthConstants.DEMO_GOOGLE_ID)
                  .email(AuthConstants.DEMO_USER_EMAIL)
                  .firstName(SampleDatasetFactory.PERSONA_FIRST_NAME)
                  .lastName(SampleDatasetFactory.PERSONA_LAST_NAME)
                  .settings(SampleDatasetFactory.personaSettings())
                  .build());
    } else {
      // Preserve the MongoDB id so demo tokens issued before a redeploy stay valid.
      existing.setEmail(AuthConstants.DEMO_USER_EMAIL);
      existing.setFirstName(SampleDatasetFactory.PERSONA_FIRST_NAME);
      existing.setLastName(SampleDatasetFactory.PERSONA_LAST_NAME);
      existing.setAvatarUrl(null);
      existing.setSettings(SampleDatasetFactory.personaSettings());
      demoUser = userRepository.save(existing);
    }

    String userId = demoUser.getId();
    profileRepository.deleteByUserId(userId);
    snapshotRepository.deleteByUserId(userId);
    transactionRepository.deleteByUserId(userId);
    newsRepository.deleteByUserId(userId);
    mcpApiKeyRepository.deleteByUserId(userId);
    zerodhaCredentialRepository.deleteByUserId(userId);
    casAutoKeyRepository.deleteByUserId(userId);
    casImportRateLimitRepository.deleteByUserId(userId);

    profileRepository.save(SampleDatasetFactory.buildProfile(userId));
    snapshotRepository.saveAll(SampleDatasetFactory.buildSnapshots(userId));
    newsRepository.saveAll(SampleDatasetFactory.buildSampleNews(userId));
    log.info("✅ Demo account reset with canonical sample dataset — id: {}", userId);
  }
}
