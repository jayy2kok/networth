package com.networth.security;

import com.networth.service.CasAutoKeyService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates {@code Authorization: Bearer nwc_<keyId>.<secret>} requests with the
 * least-privilege {@code ROLE_CAS_IMPORT}. That authority is only accepted on {@code POST
 * /api/cas/import/auto}; on every other path the {@code ROLE_USER} requirement in {@link
 * SecurityConfig} turns the same token into a {@code 403}, so a leaked token cannot reach profile,
 * dashboard, or key-management endpoints. Invalid or revoked tokens are rejected with HTTP 401 even
 * in the {@code dev} profile (before {@link com.networth.filter.DummyUserFilter} can inject a
 * synthetic user), and requests without a {@code nwc_...} token pass through untouched so JWT
 * authentication is unaffected.
 */
public class CasImportTokenFilter extends OncePerRequestFilter {

  /** Request attribute set when a {@code nwc_...} token was authenticated on this request. */
  public static final String CAS_TOKEN_AUTH_ATTR = "casAutoTokenAuthenticated";

  private static final String BEARER_PREFIX = "Bearer ";
  private static final String TOKEN_PREFIX = "nwc_";

  private final CasAutoKeyService casAutoKeyService;

  /** Creates the filter backed by the CAS auto-key service used to verify tokens. */
  public CasImportTokenFilter(CasAutoKeyService casAutoKeyService) {
    this.casAutoKeyService = casAutoKeyService;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
    if (authorization == null || !authorization.startsWith(BEARER_PREFIX)) {
      return true;
    }
    return !authorization.substring(BEARER_PREFIX.length()).trim().startsWith(TOKEN_PREFIX);
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
    String plaintextKey = authorization.substring(BEARER_PREFIX.length()).trim();

    try {
      CasAutoKeyService.VerifiedCasKey verified = casAutoKeyService.verify(plaintextKey);
      authenticate(request, verified);
      filterChain.doFilter(request, response);
    } catch (CasAutoKeyService.InvalidCasAutoKeyException exception) {
      reject(response);
    }
  }

  private void authenticate(HttpServletRequest request, CasAutoKeyService.VerifiedCasKey verified) {
    var authentication =
        new UsernamePasswordAuthenticationToken(
            verified.userId(), null, List.of(new SimpleGrantedAuthority("ROLE_CAS_IMPORT")));
    authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
    SecurityContext context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(authentication);
    SecurityContextHolder.setContext(context);
    request.setAttribute(AuthConstants.CURRENT_USER_ID_ATTR, verified.userId());
    request.setAttribute(AuthConstants.IS_DEMO_USER_ATTR, false);
    request.setAttribute(CAS_TOKEN_AUTH_ATTR, true);
  }

  private static void reject(HttpServletResponse response) throws IOException {
    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    response.getWriter().write("{\"error\":\"Invalid or revoked CAS auto-import token\"}");
  }
}