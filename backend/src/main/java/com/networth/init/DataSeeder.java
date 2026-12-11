package com.networth.init;

import com.networth.model.document.FinancialProfileDocument;
import com.networth.model.document.UserDocument;
import com.networth.repository.FinancialProfileRepository;
import com.networth.repository.SnapshotRepository;
import com.networth.repository.UserRepository;
import com.networth.security.AuthConstants;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Seeds the canonical {@code dev} dataset (docs/design.md §16, persona "Aarav Mehta") on startup in
 * the {@code dev} profile only, so the UI rewrite can be visually verified with real numbers.
 *
 * <p>Idempotent — the financial profile (and its snapshot history) is seeded only once; on restart
 * an existing profile is never duplicated or overwritten. The synthetic user is created when
 * missing and its settings are aligned with the §16 persona. All dataset content comes from {@link
 * SampleDatasetFactory}.
 */
@Component
@Profile("dev")
@Slf4j
@RequiredArgsConstructor
public class DataSeeder implements ApplicationRunner {

  private final UserRepository userRepository;
  private final FinancialProfileRepository profileRepository;
  private final SnapshotRepository snapshotRepository;

  @Override
  public void run(ApplicationArguments args) {
    UserDocument user = seedUser();
    FinancialProfileDocument existing = profileRepository.findByUserId(user.getId()).orElse(null);
    if (existing != null && !isEmpty(existing)) {
      log.info("✅ Financial profile already seeded — skipping §16 dataset seed");
      return;
    }
    // ProfileService auto-creates an empty profile on read; populate it rather than skip.
    FinancialProfileDocument profile = SampleDatasetFactory.buildProfile(user.getId());
    if (existing != null) {
      profile.setId(existing.getId());
    }
    profileRepository.save(profile);
    if (snapshotRepository.findByUserIdOrderBySnapshotDateAsc(user.getId()).isEmpty()) {
      snapshotRepository.saveAll(SampleDatasetFactory.buildSnapshots(user.getId()));
      log.info("✅ §16 snapshot history seeded");
    }
    log.info("✅ §16 canonical dataset seeded for user {}", user.getId());
  }

  private boolean isEmpty(FinancialProfileDocument profile) {
    return profile.getInvestments().isEmpty()
        && profile.getAssets().isEmpty()
        && profile.getLiabilities().isEmpty()
        && profile.getIncomes().isEmpty()
        && profile.getExpenses().isEmpty();
  }

  // ─── User ────────────────────────────────────────────────────────────────

  /** Creates the synthetic dev user when missing and aligns its settings with the §16 persona. */
  private UserDocument seedUser() {
    UserDocument user = userRepository.findByGoogleId(AuthConstants.DUMMY_GOOGLE_ID).orElse(null);
    if (user == null) {
      UserDocument saved =
          userRepository.save(
              UserDocument.builder()
                  .googleId(AuthConstants.DUMMY_GOOGLE_ID)
                  .email(AuthConstants.DUMMY_USER_EMAIL)
                  .firstName(SampleDatasetFactory.PERSONA_FIRST_NAME)
                  .lastName(SampleDatasetFactory.PERSONA_LAST_NAME)
                  .settings(SampleDatasetFactory.personaSettings())
                  .build());
      log.info("✅ Persona user seeded — id: {}", saved.getId());
      return saved;
    }

    // Existing user (e.g. seeded by an older DataSeeder): align persona fields in place.
    UserDocument updated =
        UserDocument.builder()
            .id(user.getId())
            .googleId(user.getGoogleId())
            .email(user.getEmail())
            .firstName(SampleDatasetFactory.PERSONA_FIRST_NAME)
            .lastName(SampleDatasetFactory.PERSONA_LAST_NAME)
            .avatarUrl(user.getAvatarUrl())
            .settings(SampleDatasetFactory.personaSettings())
            .createdAt(user.getCreatedAt())
            .build();
    UserDocument saved = userRepository.save(updated);
    log.info("✅ Persona settings aligned on existing user — id: {}", saved.getId());
    return saved;
  }
}
