import { useCallback, useEffect, useSyncExternalStore } from 'react'

const THEME_KEY = 'nw-theme'
const DARK_VAL = 'dark'
const LIGHT_VAL = 'light'
const SYSTEM_VAL = 'system'
const PREFERENCES = [LIGHT_VAL, DARK_VAL, SYSTEM_VAL]

/** Reads the stored theme preference ('light' | 'dark' | 'system') from localStorage. */
export function getStoredThemePreference() {
  try {
    const saved = localStorage.getItem(THEME_KEY)
    if (PREFERENCES.includes(saved)) return saved
  } catch {
    /* storage blocked */
  }
  return SYSTEM_VAL
}

/** Resolves the effective theme for a preference against the OS setting. */
export function resolveTheme(preference) {
  if (preference === SYSTEM_VAL) {
    return window.matchMedia?.('(prefers-color-scheme: dark)').matches ? DARK_VAL : LIGHT_VAL
  }
  return preference
}

/** Reads the stored preference, falling back to the resolved system theme. */
export function getInitialTheme() {
  const preference = getStoredThemePreference()
  if (preference === SYSTEM_VAL) {
    // Legacy callers (bootstrapTheme) only need the effective mode.
    return resolveTheme(preference)
  }
  return preference
}

/*
 * Theme is a single app-wide value, so it lives in a module-level store that
 * every `useTheme()` consumer subscribes to. Without this, toggling from the
 * sidebar would leave the navbar's icon stale until a remount.
 */
let currentPreference = null
const listeners = new Set()

function readTheme() {
  if (currentPreference == null) currentPreference = getStoredThemePreference()
  return currentPreference
}

function applyTheme(preference) {
  const root = document.documentElement
  if (resolveTheme(preference) === DARK_VAL) {
    root.setAttribute('data-theme', DARK_VAL)
  } else {
    root.removeAttribute('data-theme')
  }
  // The stored preference is written only by setTheme/toggleTheme — never
  // here. Writing on mount destroyed the 'system' choice (review-c D1).
}

function setThemePreference(preference) {
  if (!PREFERENCES.includes(preference)) return
  currentPreference = preference
  try {
    localStorage.setItem(THEME_KEY, preference)
  } catch {
    /* storage blocked — preference stays in memory only */
  }
  applyTheme(preference)
  listeners.forEach(listener => listener())
}

function subscribe(listener) {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

let systemMedia = null
let systemListener = null

/** Follows the OS colour scheme while the preference is 'system'. */
function ensureSystemListener() {
  if (systemMedia || typeof window.matchMedia !== 'function') return
  systemMedia = window.matchMedia('(prefers-color-scheme: dark)')
  systemListener = () => {
    if (readTheme() === SYSTEM_VAL) {
      applyTheme(SYSTEM_VAL)
      listeners.forEach(listener => listener())
    }
  }
  systemMedia.addEventListener('change', systemListener)
}

/**
 * Theme hook backed by a shared store.
 * `theme` is the stored preference ('light' | 'dark' | 'system');
 * `resolvedTheme`/`isDark` are the effective values. Applies data-theme on
 * <html> and persists explicit choices to localStorage (design.md §2).
 */
export function useTheme() {
  const theme = useSyncExternalStore(subscribe, readTheme, () => SYSTEM_VAL)
  const resolvedTheme = resolveTheme(theme)
  const isDark = resolvedTheme === DARK_VAL

  // Re-apply the stored theme when the first consumer mounts (also re-derives
  // data-theme after the module store was reset by a full page reload).
  useEffect(() => {
    applyTheme(readTheme())
    ensureSystemListener()
  }, [])

  const setTheme = useCallback(value => setThemePreference(value), [])
  const toggleTheme = useCallback(() => {
    // Toggling always sets an explicit light/dark preference (design.md §2).
    setThemePreference(resolveTheme(readTheme()) === DARK_VAL ? LIGHT_VAL : DARK_VAL)
  }, [])

  return { theme, resolvedTheme, isDark, toggleTheme, setTheme }
}
