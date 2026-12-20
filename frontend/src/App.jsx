import { useEffect } from 'react'
import { Routes, Route, Navigate, Outlet, useLocation } from 'react-router-dom'
import { useAuth } from './context/AuthContext'
import { initUmamiIfRealUser } from './utils/analytics'
import PageContainer from './components/layout/PageContainer'
import ErrorBoundary from './components/common/ErrorBoundary'
import DashboardPage from './pages/DashboardPage'
import InvestmentsPage from './pages/InvestmentsPage'
import NewsPage from './pages/NewsPage'
import AssetsPage from './pages/AssetsPage'
import LiabilitiesPage from './pages/LiabilitiesPage'
import BudgetPage from './pages/BudgetPage'
import GoalsPage from './pages/GoalsPage'
import ProfilePage from './pages/ProfilePage'
import SettingsPage from './pages/SettingsPage'
import LoginPage from './pages/LoginPage'
import AuthCallbackPage from './pages/AuthCallbackPage'
import CalculatorsIndexPage from './pages/CalculatorsIndexPage'
import CalculatorPage from './pages/CalculatorPage'

function RequireAuth({ children }) {
  const { loading, isAuthenticated } = useAuth()
  const location = useLocation()

  if (loading) {
    return (
      <div className="auth-page">
        <div className="auth-spinner" role="status" aria-label="Loading" />
      </div>
    )
  }

  if (!isAuthenticated) {
    return <Navigate to="/login" replace state={{ from: location.pathname }} />
  }

  return children
}

/**
 * Loads the Umami tracker once auth state resolves, so demo/private sessions
 * are excluded (see utils/analytics.js).
 */
function AnalyticsInit() {
  const { loading, isAuthenticated, isDemo } = useAuth()
  useEffect(() => {
    if (!loading) initUmamiIfRealUser(isAuthenticated, isDemo)
  }, [loading, isAuthenticated, isDemo])
  return null
}

function App() {
  return (
    <>
      <AnalyticsInit />
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/auth/callback" element={<AuthCallbackPage />} />

        {/* Public calculator registry (Issue #35, PUB-4) — no login required. */}
        <Route path="/calculators" element={<CalculatorsIndexPage />} />
        <Route path="/calculators/:slug" element={<CalculatorPage />} />

        <Route
          element={
            <RequireAuth>
              <PageContainer>
                {/* Route-level recovery card (design.md §11.11). */}
                <ErrorBoundary>
                  <Outlet />
                </ErrorBoundary>
              </PageContainer>
            </RequireAuth>
          }
        >
          <Route path="/" element={<DashboardPage />} />
          <Route path="/investments" element={<InvestmentsPage />} />
          <Route path="/news" element={<NewsPage />} />
          <Route path="/assets" element={<AssetsPage />} />
          <Route path="/liabilities" element={<LiabilitiesPage />} />
          <Route path="/budget" element={<BudgetPage />} />
          <Route path="/goals" element={<GoalsPage />} />
          <Route path="/profile" element={<ProfilePage />} />
          <Route path="/settings" element={<SettingsPage />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Route>
      </Routes>
    </>
  )
}

export default App
