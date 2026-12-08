import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router-dom'
import './App.css'
import App from './App'
import { AuthProvider } from './context/AuthContext'
import { ToastProvider } from './components/ui/Toast'
import { getInitialTheme } from './hooks/useTheme'

// Shared reduced-motion contract (agreed with f2-pages): SettingsPage writes
// localStorage key `nw-reduced-motion` ('true'/'false') and dispatches
// `nw-reduced-motion-change` on window; main.jsx owns applying it globally.
const REDUCED_MOTION_KEY = 'nw-reduced-motion'
const REDUCED_MOTION_EVENT = 'nw-reduced-motion-change'

function readReducedMotion() {
  try {
    return localStorage.getItem(REDUCED_MOTION_KEY) === 'true'
  } catch {
    return false
  }
}

// Apply saved theme before first paint to prevent flash.
;(function bootstrapTheme() {
  if (getInitialTheme() === 'dark') {
    document.documentElement.setAttribute('data-theme', 'dark')
  }
  // Apply reduced motion before first paint so entry animations are skipped.
  ;(function bootstrapReducedMotion() {
    if (readReducedMotion()) {
      document.documentElement.setAttribute('data-reduced-motion', 'true')
    }
  })()

  // Keep the attribute in sync while the app is open: SettingsPage toggles it
  // live via the custom event; other tabs via the storage event.
  window.addEventListener(REDUCED_MOTION_EVENT, () => {
    if (readReducedMotion()) {
      document.documentElement.setAttribute('data-reduced-motion', 'true')
    } else {
      document.documentElement.removeAttribute('data-reduced-motion')
    }
  })
  window.addEventListener('storage', event => {
    if (event.key === REDUCED_MOTION_KEY) {
      if (event.newValue === 'true') {
        document.documentElement.setAttribute('data-reduced-motion', 'true')
      } else {
        document.documentElement.removeAttribute('data-reduced-motion')
      }
    }
  })
})()

createRoot(document.getElementById('root')).render(
  <StrictMode>
    <BrowserRouter>
      <AuthProvider>
        <ToastProvider>
          <App />
        </ToastProvider>
      </AuthProvider>
    </BrowserRouter>
  </StrictMode>,
)
