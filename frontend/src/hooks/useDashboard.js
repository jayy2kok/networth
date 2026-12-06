import { useSyncExternalStore, useCallback } from 'react'
import { getDashboardSummary } from '../services/dashboard'

/*
 * Dashboard summary is a single app-wide value (Sidebar net-worth card and
 * page KPIs must agree), so it lives in a module-level store that every
 * `useDashboard()` consumer subscribes to. `invalidateFinancialData()` from
 * useSharedFinancialData.js forces a refetch after mutations.
 */

let state = { summary: null, loading: true, error: null }
const listeners = new Set()
let inflight = null

function emit() {
  listeners.forEach(listener => listener())
}

function setState(patch) {
  state = { ...state, ...patch }
  emit()
}

function load() {
  if (inflight) return inflight
  setState({ loading: true, error: null })
  inflight = getDashboardSummary()
    .then(data => setState({ summary: data, loading: false }))
    .catch(e => setState({ error: e.message, loading: false }))
    .finally(() => {
      inflight = null
    })
  return inflight
}

/** Module-level refetch — callable from invalidateFinancialData(). */
export function reloadDashboard() {
  return load()
}

function subscribe(listener) {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

export function useDashboard() {
  const snapshot = useSyncExternalStore(
    subscribe,
    () => state,
    () => state,
  )

  const reload = useCallback(() => load(), [])

  // Fetch once for the first consumer (SSR-safe snapshot equals client state).
  if (snapshot.loading && snapshot.summary == null && snapshot.error == null && !inflight) {
    load()
  }

  return { summary: snapshot.summary, loading: snapshot.loading, error: snapshot.error, reload }
}
