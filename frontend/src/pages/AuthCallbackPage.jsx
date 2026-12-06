import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { useAuth } from '../context/AuthContext'
import { Button, Spinner } from '../components'
import './AuthCallbackPage.css'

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
        <div className="auth-card auth-card--centered callback-card">
          <div className="auth-logo-mark">₹</div>
          <h1 className="auth-title">Sign-in failed</h1>
          <div className="auth-error" role="alert">
            {error}
          </div>
          <Button className="auth-google-btn" onClick={() => navigate('/login', { replace: true })}>
            Back to sign in
          </Button>
        </div>
      </div>
    )
  }

  return (
    <div className="auth-page">
      <div className="auth-card auth-card--centered callback-card">
        <div className="auth-logo-mark">₹</div>
        <h1 className="auth-title">NetWorth</h1>
        <div className="callback-card__status">
          <Spinner size="lg" label="Completing sign-in" />
          <p className="auth-sub">Securing your session…</p>
        </div>
        <Link to="/login" className="callback-card__cancel">
          Cancel
        </Link>
      </div>
    </div>
  )
}
