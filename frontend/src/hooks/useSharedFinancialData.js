/**
 * Invalidation helpers for the shared dashboard/profile stores
 * (useDashboard.js / useProfile.js). Pages and the services layer call
 * `invalidateFinancialData()` after successful mutations so the Sidebar
 * net-worth card and every KPI refresh without a full reload (review-c D6).
 *
 * The actual broadcast lives in utils/dataInvalidation.js so services can
 * trigger it without importing the hooks that import them back (avoids a
 * module cycle); the reloads are wired onto that bus here, once.
 */
import { invalidateFinancialData, subscribeInvalidations } from '../utils/dataInvalidation'
import { reloadDashboard, resetDashboard } from './useDashboard'
import { reloadProfile, resetProfile } from './useProfile'

// Wire both stores onto the refresh bus exactly once (module scope). This file
// is imported by AuthContext at bootstrap, so the listener is always registered
// before any mutation can be dispatched.
subscribeInvalidations(() => Promise.allSettled([reloadDashboard(), reloadProfile()]))

/** Refetch only the dashboard summary (KPIs, Sidebar net-worth). */
export function invalidateDashboard() {
  return reloadDashboard()
}

/**
 * Refetch the shared dashboard summary and profile together. Fires every
 * registered listener (the dashboard + profile stores by default).
 */
export { invalidateFinancialData }

/**
 * Clear both cached stores without fetching — used when switching between the
 * demo and Google sessions so stale figures never flash before the refetch.
 */
export function resetFinancialData() {
  resetDashboard()
  resetProfile()
}
