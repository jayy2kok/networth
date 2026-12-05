package com.networth.init;

import com.networth.model.document.UserDocument;
import com.networth.model.document.UserSettingsDocument;
import com.networth.repository.UserRepository;
import com.networth.security.AuthConstants;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Seeds the dummy development user on startup in the {@code dev} profile only.
 * Idempotent — skips if the user already exists.
 */
@Component
@Profile("dev")
@Slf4j
@RequiredArgsConstructor
public class DataSeeder implements ApplicationRunner {

    private final UserRepository userRepository;

    @Override
    public void run(ApplicationArguments args) {
        if (userRepository.findByGoogleId(AuthConstants.DUMMY_GOOGLE_ID).isPresent()) {
            log.info("✅ Dummy user already exists — skipping seed");
            return;
        }

        UserDocument dummy = UserDocument.builder()
                .googleId(AuthConstants.DUMMY_GOOGLE_ID)
                .email(AuthConstants.DUMMY_USER_EMAIL)
                .firstName("Dev")
                .lastName("User")
                .settings(UserSettingsDocument.builder()
                        .currencyCode("INR")
                        .retirementAge(60)
                        .expectedReturnRate(12.0)
                        .inflationRate(6.0)
                        .build())
                .build();

        UserDocument saved = userRepository.save(dummy);
        log.info("✅ Dummy user seeded — id: {}", saved.getId());
    }
}
