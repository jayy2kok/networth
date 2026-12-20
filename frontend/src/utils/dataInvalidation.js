/**
 * Minimal invalidation bus so the services layer can request a shared-data
 * refetch without importing the hooks that import it back. Keeps the
 * profile → useSharedFinancialData → useProfile → profile import graph acyclic
 * while `invalidateFinancialData()` stays callable from anywhere — pages keep
 * importing it from `hooks/useSharedFinancialData`, which re-exports it and
 * registers the store reloads on this bus exactly once.
 */

const listeners = new Set()

/** Register a refetch listener; returns an unsubscribe function. */
export function subscribeInvalidations(listener) {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

/** Fire every registered refetch and settle when each one has finished. */
export function invalidateFinancialData() {
  return Promise.allSettled([...listeners].map(listener => listener()))
}
