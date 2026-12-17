import { Link } from 'react-router-dom'
import { useAuth } from '../../context/AuthContext'
import { useTheme } from '../../hooks/useTheme'
import './PublicShell.css'

/**
 * Standalone public layout for the calculator registry (Issue #35).
 * Deliberately does NOT mount the authenticated shell — the Sidebar fetches
 * the private dashboard summary and would bounce logged-out visitors to
 * /login. Purely presentational: brand header, theme toggle and content.
 */
export default function PublicShell({ children }) {
  const { isDark, toggleTheme } = useTheme()
  const { hasToken } = useAuth()

  return (
    <div className="public-shell">
      <header className="public-shell__bar">
        <Link to="/" className="public-shell__brand" aria-label="NetWorth home">
          <span className="public-shell__mark" aria-hidden="true">
            ₹
          </span>
          <span className="public-shell__brand-name">NetWorth</span>
          <span className="public-shell__brand-divider" aria-hidden="true" />
          <span className="public-shell__brand-context">Calculators</span>
        </Link>

        <div className="public-shell__actions">
          <button
            type="button"
            className="theme-toggle-btn"
            onClick={toggleTheme}
            aria-label={isDark ? 'Switch to light mode' : 'Switch to dark mode'}
          >
            {isDark ? '☀' : '☾'}
          </button>
          {hasToken ? (
            <Link to="/" className="btn btn-secondary public-shell__cta">
              Dashboard
            </Link>
          ) : (
            <Link to="/login" className="btn btn-primary public-shell__cta">
              Sign in
            </Link>
          )}
        </div>
      </header>
      <main className="public-shell__body">{children}</main>
    </div>
  )
}
