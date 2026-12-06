import { useState, useEffect, useCallback } from 'react'
import { getSnapshots, takeSnapshot as apiTake } from '../services/dashboard'
import { useToast } from '../components/ui/Toast'
import { invalidateFinancialData } from './useSharedFinancialData'

/** "12 Dec 2026" — locale-stable day + short month + year (design.md §8.3). */
function formatSnapshotDate(date) {
  return new Intl.DateTimeFormat('en-GB', {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  }).format(date)
}

/** Parses a `YYYY-MM-DD` API date as a local calendar day (no UTC shift). */
function parseApiDate(value) {
  const [year, month, day] = value.split('-').map(Number)
  return new Date(year, month - 1, day)
}

/**
 * Phase 4: Hook for net-worth snapshot history.
 * Returns the list of snapshots used by the line chart,
 * plus a takeSnapshot() action and loading state.
 * Success/error surface as toasts ("Snapshot saved · <date>", design.md §8.3).
 */
export function useSnapshots() {
  const [snapshots, setSnapshots] = useState([])
  const [loading, setLoading] = useState(true)
  const [taking, setTaking] = useState(false)
  const [error, setError] = useState(null)
  const { toast } = useToast()

  const load = useCallback(async () => {
    try {
      setLoading(true)
      const data = await getSnapshots()
      setSnapshots(data)
      setError(null)
    } catch (e) {
      console.error('Failed to load snapshots', e)
      setError(e)
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    load()
  }, [load])

  const takeSnapshot = useCallback(async () => {
    setTaking(true)
    try {
      const saved = await apiTake()
      const savedDate = saved?.snapshotDate ? parseApiDate(saved.snapshotDate) : new Date()
      toast(`Snapshot saved · ${formatSnapshotDate(savedDate)}`, 'success')
      await Promise.all([load(), invalidateFinancialData()])
    } catch (e) {
      console.error('Failed to take snapshot', e)
      toast('Could not save the snapshot. Please try again.', 'error')
    } finally {
      setTaking(false)
    }
  }, [load, toast])

  return { snapshots, loading, taking, error, takeSnapshot, reload: load }
}
