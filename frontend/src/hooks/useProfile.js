import { useSyncExternalStore, useCallback } from 'react'
import { getProfile } from '../services/profile'

/*
 * Profile is a single app-wide value, so it lives in a module-level store
 * that every `useProfile()` consumer subscribes to. `invalidateFinancialData()`
 * from useSharedFinancialData.js forces a refetch after mutations.
 */

let state = { profile: null, loading: true, error: null }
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
  inflight = getProfile()
    .then(data => {
      if (current === generation) setState({ profile: data, loading: false })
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
export function reloadProfile() {
  return load()
}

/**
 * Drop the cached profile when the session changes (demo ↔ Google sign-in)
 * so the next consumer loads fresh data instead of flashing the old account's
 * values. Bumping `generation` makes any in-flight response a no-op.
 */
export function resetProfile() {
  generation += 1
  inflight = null
  state = { profile: null, loading: true, error: null }
  emit()
}

function subscribe(listener) {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

export function useProfile() {
  const snapshot = useSyncExternalStore(
    subscribe,
    () => state,
    () => state,
  )

  const reload = useCallback(() => load(), [])

  if (snapshot.loading && snapshot.profile == null && snapshot.error == null && !inflight) {
    load()
  }

  return { profile: snapshot.profile, loading: snapshot.loading, error: snapshot.error, reload }
}
