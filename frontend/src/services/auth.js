import api from './api'

export const exchangeCode = (code) =>
  api.post('/auth/exchange', { code }, { skipAuthRedirect: true }).then(r => r.data)

export const logout = () =>
  api.post('/auth/logout', null, { skipAuthRedirect: true }).then(r => r.data)
