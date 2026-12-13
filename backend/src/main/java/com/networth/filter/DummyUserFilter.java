package com.networth.filter;

import com.networth.model.document.UserDocument;
import com.networth.model.document.UserSettingsDocument;
import com.networth.repository.UserRepository;
import com.networth.security.AuthConstants;
import com.networth.security.CasImportTokenFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Local development only. Injects the synthetic dev user when no authenticated user has already
 * been set by {@link com.networth.security.JwtAuthenticationFilter} or {@link
 * com.networth.security.CasImportTokenFilter}. Never active without the {@code dev} profile (i.e.
 * production), and can be switched off with {@code DUMMY_AUTH_ENABLED=false} to exercise the
 * unauthenticated login flow locally.
 */
@Component
@Profile("dev")
@Order(1)
@Slf4j
@RequiredArgsConstructor
public class DummyUserFilter extends OncePerRequestFilter {

  private final UserRepository userRepository;

  /** Set {@code DUMMY_AUTH_ENABLED=false} to exercise the unauthenticated (login) flow in dev. */
  @Value("${DUMMY_AUTH_ENABLED:true}")
  private boolean enabled;

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {

    if (!enabled) {
      filterChain.doFilter(request, response);
      return;
    }

    // A JWT or a scoped nwc_... CAS token already authenticated this request; never overwrite it
    // with the synthetic dev user.
    if (request.getAttribute(AuthConstants.CURRENT_USER_ID_ATTR) != null
        || Boolean.TRUE.equals(request.getAttribute(CasImportTokenFilter.CAS_TOKEN_AUTH_ATTR))) {
      filterChain.doFilter(request, response);
      return;
    }

    UserDocument user =
        userRepository
            .findByGoogleId(AuthConstants.DUMMY_GOOGLE_ID)
            .orElseGet(this::createDummyUser);

    request.setAttribute(AuthConstants.CURRENT_USER_ID_ATTR, user.getId());
    filterChain.doFilter(request, response);
  }

  /** Safety net: creates dummy user if DataSeeder hasn't run yet. */
  private UserDocument createDummyUser() {
    log.warn("Dummy user missing — creating on demand (DataSeeder may not have run yet)");
    return userRepository.save(
        UserDocument.builder()
            .googleId(AuthConstants.DUMMY_GOOGLE_ID)
            .email(AuthConstants.DUMMY_USER_EMAIL)
            .firstName("Dev")
            .lastName("User")
            .settings(
                UserSettingsDocument.builder()
                    .currencyCode("INR")
                    .retirementAge(60)
                    .expectedReturnRate(12.0)
                    .inflationRate(6.0)
                    .build())
            .build());
  }
}
