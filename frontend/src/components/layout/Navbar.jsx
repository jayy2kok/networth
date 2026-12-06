import { useLocation, NavLink } from 'react-router-dom'
import { useTheme } from '../../hooks/useTheme'
import { useAuth } from '../../context/AuthContext'

const PAGE_META = {
  '/': { title: 'Dashboard', sub: 'Net worth, FIRE progress & financial overview' },
  '/investments': { title: 'Investments', sub: 'Portfolio performance & allocation' },
  '/news': { title: 'News Analyzer', sub: 'Portfolio news, evidence & 1–5 year hypotheses' },
  '/assets': { title: 'Assets', sub: 'Physical assets & real estate' },
  '/liabilities': { title: 'Liabilities', sub: 'Loans, EMIs & outstanding debt' },
  '/budget': { title: 'Budget', sub: 'Income, expenses & savings breakdown' },
  '/profile': { title: 'Profile', sub: 'Personal information' },
  '/settings': { title: 'Settings', sub: 'Financial parameters & preferences' },
}

export default function Navbar() {
  const { pathname } = useLocation()
  const { title, sub } = PAGE_META[pathname] ?? { title: 'NetWorth', sub: '' }
  const { isDark, toggleTheme } = useTheme()
  const { user } = useAuth()

  const initial = (user?.firstName?.[0] || user?.email?.[0] || 'U').toUpperCase()

  return (
    <header className="navbar">
      <div>
        <div className="navbar-page-title">{title}</div>
        {sub && <div className="navbar-page-sub">{sub}</div>}
      </div>

      <div className="navbar-spacer" />

      {/* Mobile-only avatar; profile, settings & sign-out live in the More sheet */}
      <div className="navbar-mobile-actions">
        <NavLink to="/profile" className="navbar-action-btn" aria-label="Profile" title="Profile">
          {user?.avatarUrl ? (
            <img
              className="user-avatar user-avatar--image"
              src={user.avatarUrl}
              alt=""
              referrerPolicy="no-referrer"
            />
          ) : (
            <span className="user-avatar">{initial}</span>
          )}
        </NavLink>
      </div>

      <button
        type="button"
        id="theme-toggle-btn"
        onClick={toggleTheme}
        className="theme-toggle-btn"
        title={isDark ? 'Switch to light mode' : 'Switch to dark mode'}
        aria-label={isDark ? 'Switch to light mode' : 'Switch to dark mode'}
      >
        {isDark ? '☀' : '☾'}
      </button>
    </header>
  )
}
