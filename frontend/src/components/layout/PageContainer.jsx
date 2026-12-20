import { useEffect, useState } from 'react'
import { NavLink, useLocation } from 'react-router-dom'
import Navbar from './Navbar'
import Sidebar, { NavIcon } from './Sidebar'
import Modal from '../common/Modal'
import Button from '../ui/Button'
import Switch from '../ui/Switch'
import { useAuth } from '../../context/AuthContext'
import { useTheme } from '../../hooks/useTheme'

const MOBILE_NAV = [
  { to: '/', icon: 'dashboard', label: 'Dashboard', end: true },
  { to: '/investments', icon: 'chart', label: 'Investments' },
  { to: '/budget', icon: 'budget', label: 'Budget' },
  { to: '/news', icon: 'news', label: 'News' },
]

const MORE_ROUTES = ['/assets', '/liabilities', '/goals', '/profile', '/settings', '/calculators']

const MORE_ITEMS = [
  { to: '/assets', icon: 'home', label: 'Assets' },
  { to: '/liabilities', icon: 'card', label: 'Liabilities' },
  { to: '/goals', icon: 'goals', label: 'Goals' },
  { to: '/profile', icon: 'user', label: 'Profile' },
  { to: '/settings', icon: 'settings', label: 'Settings' },
  { to: '/calculators', icon: 'calculator', label: 'Calculators' },
]

export default function PageContainer({ children }) {
  const [moreOpen, setMoreOpen] = useState(false)
  const { pathname } = useLocation()
  const { isDark, toggleTheme } = useTheme()
  const { user, hasToken, isDemo, logout } = useAuth()

  // SPA navigations keep the previous scroll offset; start each route at the top.
  useEffect(() => {
    window.scrollTo(0, 0)
  }, [pathname])

  const moreActive = MORE_ROUTES.some(
    route => pathname === route || pathname.startsWith(`${route}/`),
  )
  const showSignOut = Boolean(user || hasToken)

  return (
    <div className="app-shell">
      <Sidebar />
      <div className="main-area">
        <Navbar />
        {isDemo ? (
          <div className="demo-banner" role="region" aria-label="Demo mode">
            <span className="demo-banner__text">
              Demo account — sample data resets on every deployment.
            </span>
            <Button variant="secondary" size="sm" className="demo-banner__action" onClick={logout}>
              Sign in with Google
            </Button>
          </div>
        ) : null}
        <main className="page-content">{children}</main>
      </div>

      {/* Mobile bottom navigation — Home · Invest · Budget · News · More */}
      <nav className="mobile-nav" aria-label="Mobile navigation">
        {MOBILE_NAV.map(({ to, icon, label, end }) => (
          <NavLink
            key={to}
            to={to}
            end={end}
            className={({ isActive }) => `mobile-nav-item${isActive ? ' active' : ''}`}
          >
            <span className="mobile-nav-icon">
              <NavIcon name={icon} />
            </span>
            {label}
          </NavLink>
        ))}
        <button
          type="button"
          className={`mobile-nav-item${moreActive ? ' active' : ''}`}
          onClick={() => setMoreOpen(true)}
          aria-haspopup="dialog"
          aria-expanded={moreOpen}
        >
          <span className="mobile-nav-icon">
            <NavIcon name="more" />
          </span>
          More
        </button>
      </nav>

      <Modal open={moreOpen} title="More" onClose={() => setMoreOpen(false)} sheet>
        <div className="more-sheet">
          {MORE_ITEMS.map(item => (
            <NavLink
              key={item.to}
              to={item.to}
              className="more-sheet__item"
              onClick={() => setMoreOpen(false)}
            >
              <span className="nav-icon">
                <NavIcon name={item.icon} />
              </span>
              {item.label}
            </NavLink>
          ))}

          <div className="more-sheet__divider" />

          <div className="more-sheet__row">
            <Switch checked={isDark} onChange={toggleTheme} label="Dark theme" />
          </div>

          {showSignOut && (
            <button
              type="button"
              className="more-sheet__item more-sheet__item--danger"
              onClick={() => {
                setMoreOpen(false)
                logout()
              }}
            >
              <span className="nav-icon">
                <NavIcon name="logout" />
              </span>
              Sign out
            </button>
          )}
        </div>
      </Modal>
    </div>
  )
}
