package com.networth.security;

import com.networth.service.CasAutoKeyService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Stateless API security: JWT bearer authentication for {@code /api/**}, Google OAuth2 login for
 * the browser flow, and JSON 401 responses instead of redirects. Scoped {@code nwc_...} tokens are
 * accepted only on {@code POST /api/cas/import/auto} via {@link CasImportTokenFilter}.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

  private static final String[] PUBLIC_PATHS = {
    "/api/health",
    "/api/auth/config",
    "/api/auth/demo",
    "/api/auth/exchange",
    "/api/zerodha/callback",
    "/api/v1/calculators/**",
    "/api/calculators/**",
    "/oauth2/**",
    "/login/oauth2/**",
    "/swagger-ui.html",
    "/swagger-ui/**",
    "/v3/api-docs/**",
    "/error"
  };

  private final JwtService jwtService;
  private final OAuth2SuccessHandler oauth2SuccessHandler;
  private final HttpCookieOAuth2AuthorizationRequestRepository authorizationRequestRepository;
  private final CasAutoKeyService casAutoKeyService;

  /** Creates the security configuration with its required collaborators. */
  public SecurityConfig(
      JwtService jwtService,
      OAuth2SuccessHandler oauth2SuccessHandler,
      HttpCookieOAuth2AuthorizationRequestRepository authorizationRequestRepository,
      CasAutoKeyService casAutoKeyService) {
    this.jwtService = jwtService;
    this.oauth2SuccessHandler = oauth2SuccessHandler;
    this.authorizationRequestRepository = authorizationRequestRepository;
    this.casAutoKeyService = casAutoKeyService;
  }

  /** Builds the HTTP security filter chain for the API. */
  @Bean
  public SecurityFilterChain securityFilterChain(HttpSecurity http, Environment environment)
      throws Exception {
    boolean devProfile = environment.acceptsProfiles(Profiles.of("dev"));
    // The dev bypass exists for DummyUserFilter only; with it disabled, protect the API so the
    // unauthenticated (login) flow is exercised exactly like production.
    boolean dummyAuthEnabled = environment.getProperty("DUMMY_AUTH_ENABLED", Boolean.class, true);
    http.csrf(csrf -> csrf.disable())
        .cors(Customizer.withDefaults())
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            authorize -> {
              authorize.requestMatchers(PUBLIC_PATHS).permitAll();
              if (devProfile && dummyAuthEnabled) {
                authorize.anyRequest().permitAll();
              } else {
                authorize
                    .requestMatchers(HttpMethod.POST, "/api/cas/import/auto")
                    .hasAnyRole("USER", "CAS_IMPORT")
                    .anyRequest()
                    .hasRole("USER");
              }
            })
        .oauth2Login(
            oauth2 ->
                oauth2
                    .authorizationEndpoint(
                        endpoint ->
                            endpoint.authorizationRequestRepository(authorizationRequestRepository))
                    .successHandler(oauth2SuccessHandler))
        .exceptionHandling(
            exceptionHandling ->
                exceptionHandling.authenticationEntryPoint(unauthorizedEntryPoint()))
        .addFilterBefore(
            new JwtAuthenticationFilter(jwtService), UsernamePasswordAuthenticationFilter.class)
        .addFilterBefore(
            new CasImportTokenFilter(casAutoKeyService), JwtAuthenticationFilter.class);
    return http.build();
  }

  private AuthenticationEntryPoint unauthorizedEntryPoint() {
    return (request, response, authenticationException) -> {
      response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
      response.setContentType(MediaType.APPLICATION_JSON_VALUE);
      response.getWriter().write("{\"error\":\"Unauthorized\"}");
    };
  }
}