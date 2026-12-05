import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { useAuth } from '../context/AuthContext'

export default function AuthCallbackPage() {
  const [searchParams] = useSearchParams()
  const navigate = useNavigate()
  const { loginWithCode } = useAuth()
  const [error, setError] = useState(null)
  const started = useRef(false)
  const code = searchParams.get('code')

  useEffect(() => {
    // React StrictMode re-runs effects in dev; the one-time code must only
    // be exchanged once, so guard with a ref.
    if (started.current) return
    started.current = true

    if (!code) {
      setError('No authorization code was provided.')
      return
    }

    loginWithCode(code)
      .then(() => navigate('/', { replace: true }))
      .catch(err => {
        setError(err.response?.data?.error || err.message || 'Could not complete sign-in.')
      })
  }, [code, loginWithCode, navigate])

  if (error) {
    return (
      <div className="auth-page">
        <div className="auth-card">
          <div className="auth-brand">
            <div className="auth-logo-mark">₹</div>
            <div>
              <div className="auth-brand-name">NetWorth</div>
              <div className="auth-brand-tagline">Finance Tracker</div>
            </div>
          </div>

          <h1 className="auth-title">Sign-in failed</h1>
          <div className="auth-error" role="alert">
            {error}
          </div>

          <Link to="/login" className="btn btn-primary auth-google-btn">
            Back to sign in
          </Link>
        </div>
      </div>
    )
  }

  return (
    <div className="auth-page">
      <div className="auth-card auth-card--centered">
        <div className="auth-spinner" role="status" aria-label="Completing sign-in" />
        <p className="auth-sub">Completing sign-in…</p>
      </div>
    </div>
  )
}
