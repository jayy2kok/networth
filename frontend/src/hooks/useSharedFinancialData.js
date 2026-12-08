/**
 * Invalidation helpers for the shared dashboard/profile stores
 * (useDashboard.js / useProfile.js). Pages call `invalidateFinancialData()`
 * after successful mutations so the Sidebar net-worth card and every KPI
 * refresh without a full reload (review-c D6).
 */
import { reloadDashboard } from './useDashboard'
import { reloadProfile } from './useProfile'

/** Refetch only the dashboard summary (KPIs, Sidebar net-worth). */
export function invalidateDashboard() {
  return reloadDashboard()
}

/** Refetch the shared dashboard summary and profile together. */
export function invalidateFinancialData() {
  return Promise.allSettled([reloadDashboard(), reloadProfile()])
}
