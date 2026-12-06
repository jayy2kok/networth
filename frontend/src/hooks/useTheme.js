import { useCallback, useEffect, useSyncExternalStore } from 'react'

const THEME_KEY = 'nw-theme'
const DARK_VAL = 'dark'
const LIGHT_VAL = 'light'

/** Reads the saved theme from localStorage, falling back to system preference. */
export function getInitialTheme() {
  try {
    const saved = localStorage.getItem(THEME_KEY)
    if (saved === DARK_VAL || saved === LIGHT_VAL) return saved
  } catch {
    /* storage blocked */
  }
  // Fall back to system preference
  return window.matchMedia?.('(prefers-color-scheme: dark)').matches ? DARK_VAL : LIGHT_VAL
}

/*
 * Theme is a single app-wide value, so it lives in a module-level store that
 * every `useTheme()` consumer subscribes to. Without this, toggling from the
 * sidebar would leave the navbar's icon stale until a remount.
 */
let currentTheme = null
const listeners = new Set()

function readTheme() {
  if (currentTheme == null) currentTheme = getInitialTheme()
  return currentTheme
}

function applyTheme(theme) {
  const root = document.documentElement
  if (theme === DARK_VAL) {
    root.setAttribute('data-theme', DARK_VAL)
  } else {
    root.removeAttribute('data-theme')
  }
  try {
    localStorage.setItem(THEME_KEY, theme)
  } catch {
    /* storage blocked */
  }
}

function setThemeValue(theme) {
  if (theme !== DARK_VAL && theme !== LIGHT_VAL) return
  currentTheme = theme
  applyTheme(theme)
  listeners.forEach(listener => listener())
}

function subscribe(listener) {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

/**
 * Theme hook backed by a shared store.
 * Applies data-theme on <html> and persists the choice to localStorage.
 * Returns { theme: 'light'|'dark', isDark, toggleTheme, setTheme }.
 */
export function useTheme() {
  const theme = useSyncExternalStore(subscribe, readTheme, () => LIGHT_VAL)

  // Re-apply the stored theme when the first consumer mounts.
  useEffect(() => {
    applyTheme(readTheme())
  }, [])

  const setTheme = useCallback(value => setThemeValue(value), [])
  const toggleTheme = useCallback(
    () => setThemeValue(readTheme() === DARK_VAL ? LIGHT_VAL : DARK_VAL),
    [],
  )

  return { theme, isDark: theme === DARK_VAL, toggleTheme, setTheme }
}
