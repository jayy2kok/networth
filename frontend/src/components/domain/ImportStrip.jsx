import { useRef } from 'react'
import Button from '../ui/Button'
import Spinner from '../ui/Spinner'
import './domain.css'

const BUSY_STATES = new Set(['connecting', 'uploading', 'parsing'])

const BUSY_LABELS = {
  connecting: 'Connecting to Zerodha…',
  uploading: 'Uploading your CAS PDF…',
  parsing: 'Parsing statement…',
}

const TONES = {
  connecting: 'busy',
  uploading: 'busy',
  parsing: 'busy',
  success: 'success',
  partial: 'partial',
  error: 'error',
}

function statusText(state, message, summary) {
  if (message) return message
  if (BUSY_LABELS[state]) return BUSY_LABELS[state]
  if (state === 'success') return summary ? `Imported ${summary}.` : 'Import complete.'
  if (state === 'partial') {
    return summary
      ? `Imported with issues — ${summary}.`
      : 'Imported with issues. Review anything marked partial.'
  }
  if (state === 'error') return 'Import failed. Nothing was changed, so you can retry.'
  return 'Sync Zerodha or import a CAS PDF to refresh your holdings.'
}

/**
 * ImportStrip — Zerodha sync plus CAS PDF import with explicit progress
 * (design.md §9.2/§11.4). States: idle · connecting · uploading · parsing ·
 * success · partial · error. Every state shows a message, never a bare spinner.
 */
export default function ImportStrip({
  state = 'idle',
  action,
  message,
  summary,
  onSyncZerodha,
  onImportCas,
  onOpenCasModal,
  onRetry,
  onConfigureZerodha,
  needsCredentials = false,
  showActions = true,
}) {
  const fileRef = useRef(null)
  const busy = BUSY_STATES.has(state)
  const tone = TONES[state]

  const handleFile = event => {
    const input = event.target
    const [file] = input.files || []
    input.value = ''
    if (file) onImportCas?.(file)
  }

  const handleDrop = event => {
    event.preventDefault()
    if (busy) return
    const [file] = event.dataTransfer.files || []
    if (file) onImportCas?.(file)
  }

  return (
    <section className="import-strip" aria-label="Import holdings">
      {showActions ? (
        <>
          <div className="import-strip__action">
            <span className="import-strip__label">Zerodha</span>
            <Button
              variant="secondary"
              onClick={onSyncZerodha}
              disabled={busy || !onSyncZerodha}
              loading={busy && action === 'zerodha'}
            >
              Sync Zerodha
            </Button>
            <span className="import-strip__help">Pulls your latest equity holdings.</span>
          </div>

          <div className="import-strip__divider" aria-hidden="true" />

          <div
            className="import-strip__action"
            onDragOver={event => event.preventDefault()}
            onDrop={handleDrop}
          >
            <span className="import-strip__label">CAS statement</span>
            <Button
              variant="secondary"
              onClick={() => (onOpenCasModal ? onOpenCasModal() : fileRef.current?.click())}
              disabled={busy || (!onImportCas && !onOpenCasModal)}
              loading={busy && action === 'cas'}
            >
              Import CAS PDF
            </Button>
            <span className="import-strip__help">
              Drop a CAS PDF here or open the guided import.
            </span>
            <input
              ref={fileRef}
              type="file"
              accept="application/pdf,.pdf"
              className="sr-only"
              onChange={handleFile}
              tabIndex={-1}
              aria-hidden="true"
            />
          </div>
        </>
      ) : null}

      <div
        className={`import-strip__status${tone ? ` import-strip__status--${tone}` : ''}`}
        role={state === 'error' ? 'alert' : 'status'}
      >
        {busy ? <Spinner size="sm" label={BUSY_LABELS[state]} /> : null}
        <span>{statusText(state, message, summary)}</span>
        {needsCredentials && onConfigureZerodha ? (
          <Button
            variant="ghost"
            size="sm"
            className="import-strip__retry"
            onClick={onConfigureZerodha}
          >
            Update Zerodha keys
          </Button>
        ) : (state === 'error' || state === 'partial') && onRetry ? (
          <Button variant="ghost" size="sm" className="import-strip__retry" onClick={onRetry}>
            Retry
          </Button>
        ) : null}
      </div>
    </section>
  )
}
