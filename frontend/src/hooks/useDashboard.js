import { useSyncExternalStore, useCallback, useEffect, useRef } from 'react'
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
let generation = 0

function emit() {
  listeners.forEach(listener => listener())
}

function setState(patch) {
  state = { ...state, ...patch }
  emit()
}

function load() {
  if (inflight) return inflight
  const current = generation
  setState({ loading: true, error: null })
  inflight = getDashboardSummary()
    .then(data => {
      if (current === generation) setState({ summary: data, loading: false })
    })
    .catch(e => {
      if (current === generation) setState({ error: e.message, loading: false })
    })
    .finally(() => {
      if (current === generation) inflight = null
    })
  return inflight
}

/** Module-level refetch — callable from invalidateFinancialData(). */
export function reloadDashboard() {
  return load()
}

/**
 * Drop the cached summary when the session changes (demo ↔ Google sign-in)
 * so the next consumer loads fresh data instead of flashing the old account's
 * values. Bumping `generation` makes any in-flight response a no-op.
 */
export function resetDashboard() {
  generation += 1
  inflight = null
  state = { summary: null, loading: true, error: null }
  emit()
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

  // Revalidate on re-entry: a consumer mounting while cached data exists
  // (e.g. navigating back to Dashboard after editing settings or holdings)
  // shows the cached value instantly and silently refetches in the
  // background. Explicit invalidations after mutations remain the primary
  // freshness mechanism; this catches the ones nobody wired up. The effect
  // reads the module store rather than the component snapshot so it runs
  // exactly once per consumer mount — the "navigated back here" event —
  // and `load()` dedupes in-flight requests via the module `inflight` guard.
  const lastSeen = useRef(0)
  useEffect(() => {
    if (state.summary != null && Date.now() - lastSeen.current > 2000) {
      lastSeen.current = Date.now()
      load()
    }
  }, [])

  return { summary: snapshot.summary, loading: snapshot.loading, error: snapshot.error, reload }
}
