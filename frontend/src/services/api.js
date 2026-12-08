import axios from 'axios'

/** localStorage key holding the JWT issued by the backend. */
export const AUTH_TOKEN_KEY = 'networth_auth_token'

/** sessionStorage key guarding against redirect loops between / and /login. */
const AUTH_REDIRECT_GUARD_KEY = 'networth_auth_redirect_at'
const AUTH_REDIRECT_GUARD_MS = 5000

/**
 * Axios instance for all API calls.
 * Base URL is /api in Vite dev and Docker Nginx; Vercel sets
 * VITE_API_BASE_URL=https://networth-api.duckdns.org/api.
 */
const api = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || '/api',
  headers: { 'Content-Type': 'application/json' },
})

/**
 * Origin of the backend, used for full-page OAuth navigations.
 * Returns '' when the app talks to a relative /api (Vite/Nginx proxy),
 * or e.g. https://networth-api.duckdns.org for cross-origin Vercel prod.
 */
export function getBackendOrigin() {
  return (import.meta.env.VITE_API_BASE_URL || '').replace(/\/api\/?$/, '')
}

export function getStoredToken() {
  try {
    return localStorage.getItem(AUTH_TOKEN_KEY)
  } catch {
    return null
  }
}

export function setStoredToken(token) {
  try {
    localStorage.setItem(AUTH_TOKEN_KEY, token)
  } catch {
    /* storage unavailable — session stays in memory only */
  }
}

export function clearStoredToken() {
  try {
    localStorage.removeItem(AUTH_TOKEN_KEY)
  } catch {
    /* ignore */
  }
}

api.interceptors.request.use(config => {
  const token = getStoredToken()
  if (token) {
    // Axios request configs are mutable by design; this is the documented
    // interceptor pattern for attaching an auth header.
    // eslint-disable-next-line no-param-reassign
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

api.interceptors.response.use(
  response => response,
  error => {
    const status = error.response?.status
    const config = error.config || {}
    const url = config.url || ''

    // Auth probes and the one-time code exchange must never trigger a
    // redirect; they resolve unauthenticated state themselves.
    const isAuthProbe =
      config.skipAuthRedirect === true || url.includes('/auth/me') || url.includes('/auth/exchange')

    if (status === 401 && !isAuthProbe) {
      const path = window.location.pathname
      const onAuthPage = path === '/login' || path.startsWith('/auth/callback')
      if (!onAuthPage) {
        clearStoredToken()
        // If /api/auth/me still reports a session, /login bounces straight
        // back here; throttle so a partial backend failure cannot loop.
        let redirectedRecently = false
        try {
          const lastRedirectAt = Number(sessionStorage.getItem(AUTH_REDIRECT_GUARD_KEY) || 0)
          redirectedRecently = Date.now() - lastRedirectAt < AUTH_REDIRECT_GUARD_MS
          sessionStorage.setItem(AUTH_REDIRECT_GUARD_KEY, String(Date.now()))
        } catch {
          /* storage unavailable — redirect without the guard */
        }
        if (!redirectedRecently) {
          // Session expired, not a fresh sign-out: surface the message on
          // /login (design.md §11.11).
          window.location.assign('/login?error=session_expired')
        }
      }
    }

    const msg = error.response?.data?.error || error.message
    console.error(`[API] ${config.method?.toUpperCase()} ${url} →`, msg)
    return Promise.reject(error)
  },
)

export default api
