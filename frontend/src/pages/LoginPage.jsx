import { useEffect, useRef, useState } from 'react'
import { Navigate, useLocation, useSearchParams } from 'react-router-dom'
import { useAuth } from '../context/AuthContext'
import { getBackendOrigin } from '../services/api'
import * as authApi from '../services/auth'
import { useTheme } from '../hooks/useTheme'
import { Button } from '../components'
import './LoginPage.css'

const ERROR_MESSAGES = {
  access_denied: 'Google sign-in was cancelled.',
  email_not_allowed: 'This Google account is not on the allowlist.',
  not_allowed: 'This Google account is not on the allowlist.',
  email_not_verified: 'Your Google email address is not verified.',
  session_expired: 'Your session has expired. Please sign in again.',
}

/**
 * If the OAuth start URL never loads (backend unreachable), the page never
 * unloads — this timer reveals the network-error state.
 */
const NETWORK_FALLBACK_MS = 4000

function GoogleIcon() {
  return (
    <svg width="18" height="18" viewBox="0 0 18 18" aria-hidden="true">
      <path
        fill="#4285F4"
        d="M17.64 9.2c0-.64-.06-1.25-.16-1.84H9v3.48h4.84a4.14 4.14 0 0 1-1.8 2.72v2.26h2.91c1.7-1.57 2.69-3.88 2.69-6.62z"
      />
      <path
        fill="#34A853"
        d="M9 18c2.43 0 4.47-.8 5.96-2.18l-2.91-2.26c-.81.54-1.84.86-3.05.86-2.34 0-4.33-1.58-5.04-3.71H.96v2.33A9 9 0 0 0 9 18z"
      />
      <path
        fill="#FBBC05"
        d="M3.96 10.71a5.41 5.41 0 0 1 0-3.42V4.96H.96a9 9 0 0 0 0 8.08l3-2.33z"
      />
      <path
        fill="#EA4335"
        d="M9 3.58c1.32 0 2.5.45 3.44 1.35l2.58-2.58C13.47.89 11.43 0 9 0A9 9 0 0 0 .96 4.96l3 2.33C4.67 5.16 6.66 3.58 9 3.58z"
      />
    </svg>
  )
}

export default function LoginPage() {
  const { isAuthenticated, loading, loginAsDemo } = useAuth()
  const [searchParams] = useSearchParams()
  const location = useLocation()
  const { isDark, toggleTheme } = useTheme()
  const [redirecting, setRedirecting] = useState(false)
  const [networkError, setNetworkError] = useState(false)
  const [demoEnabled, setDemoEnabled] = useState(false)
  const [demoLoading, setDemoLoading] = useState(false)
  const [demoError, setDemoError] = useState(null)
  const fallbackTimer = useRef(null)

  useEffect(() => () => clearTimeout(fallbackTimer.current), [])

  // Ask the backend whether the public demo account is available. Hide the
  // button on any failure or when the deployment has it turned off.
  useEffect(() => {
    let cancelled = false
    authApi
      .getAuthConfig()
      .then(config => {
        if (!cancelled) setDemoEnabled(Boolean(config?.demoEnabled))
      })
      .catch(() => {
        if (!cancelled) setDemoEnabled(false)
      })
    return () => {
      cancelled = true
    }
  }, [])

  if (loading) {
    return (
      <div className="auth-page">
        <div className="auth-spinner" role="status" aria-label="Checking session" />
      </div>
    )
  }

  if (isAuthenticated) {
    // RequireAuth stores the attempted route in location.state.from — return
    // the user there after a successful sign-in (review-c D9).
    const from = location.state?.from
    return <Navigate to={from || '/'} replace />
  }

  const oauthError = searchParams.get('error')
  const errorMessage =
    demoError ||
    (networkError
      ? 'Could not reach the sign-in server. Check your connection and try again.'
      : oauthError
        ? ERROR_MESSAGES[oauthError] || `Sign-in failed (${oauthError}).`
        : null)

  const startDemoLogin = async () => {
    setDemoLoading(true)
    setDemoError(null)
    setNetworkError(false)
    try {
      await loginAsDemo()
    } catch (demoLoginError) {
      setDemoError(
        demoLoginError.response?.data?.error ||
          'Could not start the demo session. Please try again.',
      )
    } finally {
      setDemoLoading(false)
    }
  }

  const startGoogleSignIn = () => {
    setRedirecting(true)
    setNetworkError(false)
    setDemoError(null)
    clearTimeout(fallbackTimer.current)
    fallbackTimer.current = setTimeout(() => {
      setRedirecting(false)
      setNetworkError(true)
    }, NETWORK_FALLBACK_MS)
    window.location.href = `${getBackendOrigin()}/oauth2/authorization/google`
  }

  return (
    <div className="auth-page">
      <div className="auth-card login-card">
        <button
          type="button"
          className="theme-toggle-btn login-card__theme"
          onClick={toggleTheme}
          aria-label={isDark ? 'Switch to light mode' : 'Switch to dark mode'}
        >
          {isDark ? '☀' : '☾'}
        </button>

        <div className="auth-brand">
          <div className="auth-logo-mark">₹</div>
          <div>
            <div className="auth-brand-name">NetWorth</div>
            <div className="auth-brand-tagline">Finance Tracker</div>
          </div>
        </div>

        <h1 className="auth-title">Sign in</h1>
        <p className="auth-sub">Track your net worth, budget and FIRE plan in one place.</p>

        {errorMessage && (
          <div className="auth-error" role="alert">
            {errorMessage}
          </div>
        )}

        <Button
          className="auth-google-btn"
          onClick={startGoogleSignIn}
          loading={redirecting}
          disabled={redirecting}
        >
          <GoogleIcon />
          {redirecting ? 'Redirecting…' : 'Continue with Google'}
        </Button>

        {demoEnabled ? (
          <>
            <div className="auth-divider" role="separator" aria-label="or">
              <span aria-hidden="true">or</span>
            </div>
            <Button
              variant="secondary"
              className="auth-demo-btn"
              onClick={startDemoLogin}
              loading={demoLoading}
              disabled={redirecting || demoLoading}
            >
              Try Demo Account
            </Button>
          </>
        ) : null}

        <p className="auth-note">
          {demoEnabled
            ? 'Explore with sample data (resets on every deployment), or sign in with an authorised Google account.'
            : 'Only authorised Google accounts can access this deployment.'}
        </p>
      </div>
    </div>
  )
}
