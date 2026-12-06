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
  inflight = getProfile()
    .then(data => setState({ profile: data, loading: false }))
    .catch(e => setState({ error: e.message, loading: false }))
    .finally(() => {
      inflight = null
    })
  return inflight
}

/** Module-level refetch — callable from invalidateFinancialData(). */
export function reloadProfile() {
  return load()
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
