import { useLocation, NavLink } from 'react-router-dom'
import { useTheme } from '../../hooks/useTheme'
import { useSnapshots } from '../../hooks/useSnapshots'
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

/* Pages with a global header Snapshot action (design.md §8.3);
   Dashboard renders its own hero action. */
const SNAPSHOT_PATHS = new Set(['/investments', '/assets', '/liabilities', '/budget'])

function CameraIcon() {
  return (
    <svg
      aria-hidden="true"
      width="16"
      height="16"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.7"
      strokeLinecap="round"
      strokeLinejoin="round"
    >
      <path d="M4 8h3l2-3h6l2 3h3a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1z" />
      <circle cx="12" cy="14" r="3.5" />
    </svg>
  )
}

export default function Navbar() {
  const { pathname } = useLocation()
  const { title, sub } = PAGE_META[pathname] ?? { title: 'NetWorth', sub: '' }
  const { isDark, toggleTheme } = useTheme()
  const { taking, takeSnapshot } = useSnapshots()
  const { user } = useAuth()

  const initial = (user?.firstName?.[0] || user?.email?.[0] || 'U').toUpperCase()
  const showSnapshot = SNAPSHOT_PATHS.has(pathname)

  return (
    <header className="navbar">
      {/* Mobile-only brand: the sidebar is hidden on phones, so the top bar
          carries the NetWorth mark (design.md §8.3). */}
      <NavLink to="/" className="navbar-brand" aria-label="NetWorth home">
        <span className="navbar-brand-mark" aria-hidden="true">
          ₹
        </span>
        <span className="navbar-brand-name">NetWorth</span>
      </NavLink>

      <div className="navbar-titles">
        <div className="navbar-page-title">{title}</div>
        {sub && <div className="navbar-page-sub">{sub}</div>}
      </div>

      <div className="navbar-spacer" />

      {/* Global header Snapshot action on portfolio pages (design.md §8.3);
          collapses to an icon button on mobile. */}
      {showSnapshot && (
        <button
          type="button"
          className="btn btn-primary navbar-snapshot-btn"
          onClick={takeSnapshot}
          disabled={taking}
          aria-label="Take snapshot"
        >
          {taking && <span className="spinner" aria-hidden="true" />}
          <CameraIcon />
          <span className="navbar-snapshot-btn__label">{taking ? 'Saving…' : 'Snapshot'}</span>
        </button>
      )}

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
