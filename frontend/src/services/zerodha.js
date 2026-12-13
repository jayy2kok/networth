import api, { getBackendOrigin } from './api'

export const getZerodhaCredentials = () => api.get('/zerodha/credentials').then(r => r.data)
export const saveZerodhaCredentials = payload =>
  api.put('/zerodha/credentials', payload).then(r => r.data)
export const deleteZerodhaCredentials = () => api.delete('/zerodha/credentials')
export const getZerodhaLoginUrl = () => api.get('/zerodha/login-url').then(r => r.data)

/**
 * A 401 here means the user's Kite Key/Secret or request token is invalid,
 * not that the NetWorth session expired, so keep the global interceptor from
 * treating it as a sign-out and let the page offer the credentials recovery.
 */
export const syncZerodhaPortfolio = requestToken =>
  api.post('/zerodha/sync', { requestToken }, { skipAuthRedirect: true }).then(r => r.data)

/**
 * Redirect URL to register on the user's Kite Connect app. In dev and Docker
 * the backend is proxied under the app origin; on Vercel it is the API origin.
 */
export const getZerodhaCallbackUrl = () =>
  `${getBackendOrigin() || window.location.origin}/api/zerodha/callback`
