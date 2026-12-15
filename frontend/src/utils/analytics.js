/**
 * Lazily loads the self-hosted Umami tracker for authenticated, non-demo users.
 *
 * Gated by env: without `VITE_UMAMI_URL` and `VITE_UMAMI_WEBSITE_ID` nothing
 * happens, so local dev and deployments without analytics are unaffected. The
 * script is injected at runtime only once the session is known to be a real
 * (non-demo) user, keeping the shared public demo account out of the numbers.
 * Umami auto-tracks page views and history navigation, so no per-route calls
 * are needed. The backend records the authoritative adoption events (login,
 * CAS import, Zerodha sync) server-side in AnalyticsEventService; this tracker
 * only adds traffic context (visits, referrers, devices).
 */
let loaded = false

export function initUmamiIfRealUser(isAuthenticated, isDemo) {
  if (loaded || !isAuthenticated || isDemo) return
  const umamiUrl = import.meta.env.VITE_UMAMI_URL?.trim()
  const websiteId = import.meta.env.VITE_UMAMI_WEBSITE_ID?.trim()
  if (!umamiUrl || !websiteId) return

  const script = document.createElement('script')
  script.async = true
  script.src = `${umamiUrl.replace(/\/+$/, '')}/script.js`
  script.setAttribute('data-website-id', websiteId)
  document.head.appendChild(script)
  loaded = true
}
