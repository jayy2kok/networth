import api from './api'

export const getAuthConfig = () =>
  api.get('/auth/config', { skipAuthRedirect: true }).then(r => r.data)

export const loginDemo = () =>
  api.post('/auth/demo', null, { skipAuthRedirect: true }).then(r => r.data)

export const exchangeCode = code =>
  api.post('/auth/exchange', { code }, { skipAuthRedirect: true }).then(r => r.data)

export const logout = () =>
  api.post('/auth/logout', null, { skipAuthRedirect: true }).then(r => r.data)
