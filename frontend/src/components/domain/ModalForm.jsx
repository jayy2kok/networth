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

  return (
    <Modal open={open} title={title} onClose={safeClose} size={wide ? 'wide' : 'md'}>
      <form onSubmit={onSubmit} noValidate>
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
