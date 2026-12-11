import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import api, { clearStoredToken, getStoredToken, setStoredToken } from '../services/api'
import * as authApi from '../services/auth'
import { resetFinancialData } from '../hooks/useSharedFinancialData'

const AuthContext = createContext(null)

/**
 * Loads the current user once on mount.
 *
 * - With a stored JWT: GET /api/auth/me restores the session.
 * - Without a token: still probes /api/auth/me once so the backend `dev`
 *   profile (DummyUserFilter) auto-authenticates locally. A 401 simply
 *   means the visitor is unauthenticated.
 */
export function AuthProvider({ children }) {
  const navigate = useNavigate()
  const [user, setUser] = useState(null)
  const [loading, setLoading] = useState(true)
  const [hasToken, setHasToken] = useState(() => Boolean(getStoredToken()))
  const probeStarted = useRef(false)

  const reloadUser = useCallback(async () => {
    try {
      const { data } = await api.get('/auth/me', { skipAuthRedirect: true })
      setUser(data)
      return data
    } catch (error) {
      if (error.response?.status === 401) {
        if (getStoredToken()) clearStoredToken()
        setHasToken(false)
      }
      setUser(null)
      return null
    }
  }, [])

  useEffect(() => {
    if (probeStarted.current) return
    probeStarted.current = true
    reloadUser().finally(() => setLoading(false))
  }, [reloadUser])

  const loginWithCode = useCallback(
    async code => {
      resetFinancialData()
      const data = await authApi.exchangeCode(code)
      if (data?.token) {
        setStoredToken(data.token)
        setHasToken(true)
      }
      if (data?.user) {
        setUser(data.user)
        return data.user
      }
      return reloadUser()
    },
    [reloadUser],
  )

  const loginAsDemo = useCallback(async () => {
    resetFinancialData()
    const data = await authApi.loginDemo()
    if (data?.token) {
      setStoredToken(data.token)
      setHasToken(true)
    }
    if (data?.user) {
      setUser(data.user)
      return data.user
    }
    return reloadUser()
  }, [reloadUser])

  const logout = useCallback(async () => {
    try {
      await authApi.logout()
    } catch {
      /* best effort — the client-side session is cleared regardless */
    }
    clearStoredToken()
    setHasToken(false)
    setUser(null)
    resetFinancialData()
    navigate('/login', { replace: true })
  }, [navigate])

  const value = useMemo(
    () => ({
      user,
      loading,
      isAuthenticated: Boolean(user),
      isDemo: Boolean(user?.demo),
      hasToken,
      loginWithCode,
      loginAsDemo,
      logout,
      reloadUser,
    }),
    [user, loading, hasToken, loginWithCode, loginAsDemo, logout, reloadUser],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth() {
  const context = useContext(AuthContext)
  if (!context) {
    throw new Error('useAuth must be used within an AuthProvider')
  }
  return context
}
