import api from './api'
import { invalidateFinancialData } from '../utils/dataInvalidation'

export const getProfile = () => api.get('/profile').then(r => r.data)

// Investments
export const addInvestment = data => api.post('/profile/investments', data).then(r => r.data)
export const updateInvestment = (id, data) =>
  api.put(`/profile/investments/${id}`, data).then(r => r.data)
export const deleteInvestment = id => api.delete(`/profile/investments/${id}`).then(r => r.data)

// Assets
export const addAsset = data => api.post('/profile/assets', data).then(r => r.data)
export const updateAsset = (id, data) => api.put(`/profile/assets/${id}`, data).then(r => r.data)
export const deleteAsset = id => api.delete(`/profile/assets/${id}`).then(r => r.data)

// Liabilities
export const addLiability = data => api.post('/profile/liabilities', data).then(r => r.data)
export const updateLiability = (id, data) =>
  api.put(`/profile/liabilities/${id}`, data).then(r => r.data)
export const deleteLiability = id => api.delete(`/profile/liabilities/${id}`).then(r => r.data)

// Incomes
export const addIncome = data => api.post('/profile/incomes', data).then(r => r.data)
export const updateIncome = (id, data) => api.put(`/profile/incomes/${id}`, data).then(r => r.data)
export const deleteIncome = id => api.delete(`/profile/incomes/${id}`).then(r => r.data)

// Expenses
export const addExpense = data => api.post('/profile/expenses', data).then(r => r.data)
export const updateExpense = (id, data) =>
  api.put(`/profile/expenses/${id}`, data).then(r => r.data)
export const deleteExpense = id => api.delete(`/profile/expenses/${id}`).then(r => r.data)

// Goals (Issue #34). Every mutation invalidates the shared dashboard/profile
// stores so the Sidebar KPIs, the /goals page and the Dashboard goals card all
// refresh together (the page never needs to call reload() itself).
export const addGoal = async data => {
  const result = await api.post('/profile/goals', data).then(r => r.data)
  await invalidateFinancialData()
  return result
}
export const updateGoal = async (id, data) => {
  const result = await api.put(`/profile/goals/${id}`, data).then(r => r.data)
  await invalidateFinancialData()
  return result
}
export const deleteGoal = async id => {
  // DELETE returns 204 No Content — an empty body, so no `r.data` handling.
  await api.delete(`/profile/goals/${id}`)
  await invalidateFinancialData()
}

/**
 * Flips the profile-level auto-assign-by-maturity toggle (Issue #37). The
 * response is the updated FinancialProfileDocument; the shared stores are
 * invalidated so the /goals page and Dashboard goals card reflect the new
 * waterfall immediately.
 */
export const updateGoalSettings = async autoAssignGoals => {
  const result = await api.put('/profile/goals/settings', { autoAssignGoals }).then(r => r.data)
  await invalidateFinancialData()
  return result
}

// Mutual Funds — CAS Import
export const importCAS = (file, password) => {
  const fd = new FormData()
  fd.append('file', file)
  fd.append('password', password)
  return api
    .post('/cas/import', fd, {
      headers: { 'Content-Type': 'multipart/form-data' },
    })
    .then(r => r.data)
}

// CAS import cooldown + optional Gmail auto-sync tokens
export const getCasImportStatus = () => api.get('/cas/import/status').then(r => r.data)

export const listCasAutoKeys = () => api.get('/cas/auto-keys').then(r => r.data)

export const createCasAutoKey = data => api.post('/cas/auto-keys', data).then(r => r.data)

export const revokeCasAutoKey = (id, permanent = false) =>
  api.delete(`/cas/auto-keys/${id}`, { params: { permanent } })

export const getTransactions = (investmentId, type = 'ALL') =>
  api.get(`/investments/${investmentId}/transactions`, { params: { type } }).then(r => r.data)

export const refreshNav = () => api.post('/investments/refresh-nav').then(r => r.data)
