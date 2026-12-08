import { createContext, useCallback, useContext, useMemo, useRef, useState } from 'react'
import { createPortal } from 'react-dom'

const ToastContext = createContext(null)

/**
 * ToastProvider — renders dismissible toasts into a portal viewport.
 * Call `useToast().toast(message, 'success' | 'error' | 'info')`.
 */
export function ToastProvider({ children }) {
  const [toasts, setToasts] = useState([])
  const nextId = useRef(0)

  const dismiss = useCallback(id => {
    setToasts(list => list.filter(item => item.id !== id))
  }, [])

  const toast = useCallback(
    (message, variant = 'info', duration = 4000) => {
      nextId.current += 1
      const id = nextId.current
      setToasts(list => [...list, { id, message, variant }])
      if (duration > 0) {
        window.setTimeout(() => dismiss(id), duration)
      }
      return id
    },
    [dismiss],
  )

  const value = useMemo(() => ({ toast, dismiss }), [toast, dismiss])

  return (
    <ToastContext.Provider value={value}>
      {children}
      {createPortal(
        <div className="toast-viewport" role="region" aria-label="Notifications">
          {toasts.map(item => (
            <div
              key={item.id}
              className={`toast toast--${item.variant}`}
              role={item.variant === 'error' ? 'alert' : 'status'}
            >
              <span className="toast__message">{item.message}</span>
              <button
                type="button"
                className="toast__close"
                onClick={() => dismiss(item.id)}
                aria-label="Dismiss notification"
              >
                ✕
              </button>
            </div>
          ))}
        </div>,
        document.body,
      )}
    </ToastContext.Provider>
  )
}

export function useToast() {
  const context = useContext(ToastContext)
  if (!context) throw new Error('useToast must be used inside a ToastProvider')
  return context
}
