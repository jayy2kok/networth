/**
 * Lazy-loads the self-hosted Umami tracker for authenticated, non-demo users.
 *
 * Gated by env: without `VITE_UMAMI_URL` and `VITE_UMAMI_WEBSITE_ID` nothing
 * happens, so local dev and deployments without analytics are unaffected. The
 * script is injected at runtime only once the session is known to be a real
 * (non-demo) user, keeping the shared public demo account out of the numbers.
 * Umami auto-tracks page views and history navigation, so no per-route calls
 * are needed. The backend records the authoritative adoption events (login,
 * CAS import, Zerodha sync) server-side in AnalyticsEventService; this tracker
 * only adds traffic context (visits, referrers, devices).
 *
 * Sends are gated per event, not just at load. `alive` is re-evaluated on
 * every auth change, and a `before-send` hook vetoes the tracker's pageview/
 * activity sends while the current session is a guest or the demo account.
 * Without this, sign-out followed by a demo login in the same SPA session
 * would keep Umami's history auto-tracker live (its listeners persist once
 * the script runs), leaking demo traffic into the numbers.
 */
let loaded = false
let alive = false

/* Umami resolves `data-before-send` to a property lookup on `window` at send
 * time and drops the event when the hook returns a falsy payload. The closure
 * re-reads `alive`, so the veto reflects the session that is active right now,
 * not the one that first injected the script. */
window.networthUmamiBeforeSend = (_type, payload) => (alive ? payload : null)

export function initUmamiIfRealUser(isAuthenticated, isDemo) {
  alive = Boolean(isAuthenticated && !isDemo)
  if (loaded || !alive) return
  const umamiUrl = import.meta.env.VITE_UMAMI_URL?.trim()
  const websiteId = import.meta.env.VITE_UMAMI_WEBSITE_ID?.trim()
  if (!umamiUrl || !websiteId) return

  const script = document.createElement('script')
  script.async = true
  script.src = `${umamiUrl.replace(/\/+$/, '')}/script.js`
  script.setAttribute('data-website-id', websiteId)
  script.setAttribute('data-before-send', 'networthUmamiBeforeSend')
  document.head.appendChild(script)
  loaded = true
}
