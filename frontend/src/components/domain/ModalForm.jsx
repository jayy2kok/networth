import { useEffect, useRef } from 'react'
import Modal from '../common/Modal'
import Button from '../ui/Button'
import './domain.css'

/**
 * Shared shell for the domain form modals: Modal + form + server-error slot +
 * footer actions. Each form owns its fields and validation; the parent owns
 * the API call and passes `submitting` / `error`.
 */
export default function ModalForm({
  open,
  title,
  onClose,
  onSubmit,
  submitLabel = 'Save',
  submitting = false,
  error,
  wide = false,
  children,
}) {
  const safeClose = () => {
    if (!submitting) onClose()
  }

  // A fast double-click can dispatch both submits before `submitting` re-renders;
  // hold a synchronous lock so only the first one reaches the API.
  const locked = useRef(false)
  const submittingRef = useRef(submitting)

  useEffect(() => {
    submittingRef.current = submitting
    if (!submitting) locked.current = false
  }, [submitting])

  useEffect(() => {
    if (open) locked.current = false
  }, [open])

  const handleSubmit = event => {
    if (locked.current) {
      event.preventDefault()
      return
    }
    locked.current = true
    onSubmit(event)
    // A rejected form never starts a request, so release the lock and let the
    // person correct the field and submit again.
    queueMicrotask(() => {
      if (!submittingRef.current) locked.current = false
    })
  }

  return (
    <Modal open={open} title={title} onClose={safeClose} size={wide ? 'wide' : 'md'}>
      <form onSubmit={handleSubmit} noValidate>
        {children}
        {error ? (
          <div className="domain-form__error" role="alert">
            {error}
          </div>
        ) : null}
        <div className="modal-footer">
          <Button type="button" variant="secondary" onClick={safeClose} disabled={submitting}>
            Cancel
          </Button>
          <Button type="submit" loading={submitting} disabled={submitting}>
            {submitLabel}
          </Button>
        </div>
      </form>
    </Modal>
  )
}
