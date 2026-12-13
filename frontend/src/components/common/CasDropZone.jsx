import { useCallback, useEffect, useId, useRef, useState } from 'react'
import { useAuth } from '../../context/AuthContext'
import * as profileApi from '../../services/profile'
import { inspectCasPdf } from '../../utils/casPdfPreflight'
import Badge from '../ui/Badge'
import Button from '../ui/Button'
import Field from '../ui/Field'
import SegmentedControl from '../ui/SegmentedControl'
import Modal from './Modal'
import CasAutoSyncPanel from './CasAutoSyncPanel'
import CasGenerationGuide from './CasGenerationGuide'
import '../domain/domain.css'

const MAX_FILE_BYTES = 20 * 1024 * 1024
const DEFAULT_COOLDOWN_MINUTES = 10

const MODE_OPTIONS = [
  { value: 'upload', label: 'Upload PDF' },
  { value: 'auto', label: 'Auto-Sync via Gmail (Optional · Free)' },
]

function formatCountdown(totalSeconds) {
  const safeSeconds = Math.max(0, Math.ceil(totalSeconds))
  return `${Math.floor(safeSeconds / 60)}m ${safeSeconds % 60}s`
}

function UploadIcon() {
  return (
    <svg
      className="cas-dropzone__icon"
      width="32"
      height="32"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.6"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      focusable="false"
    >
      <path d="M12 16V4" />
      <path d="m7 9 5-5 5 5" />
      <path d="M4 16v3a1 1 0 0 0 1 1h14a1 1 0 0 0 1-1v-3" />
    </svg>
  )
}

function CheckIcon() {
  return (
    <svg
      width="22"
      height="22"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2.4"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      focusable="false"
    >
      <path d="m4.5 12.5 5 5 10-11" />
    </svg>
  )
}

/**
 * CasDropZone — guided CAS import.
 *
 * Tab 1 uploads a CAMS/KFintech PDF (with a client-side magic-byte and
 * `/Encrypt` pre-flight), the free CAS generation guide, a password field and
 * the per-user 10-minute cooldown countdown. Tab 2 is the optional ₹0 Gmail
 * auto-sync: scoped `nwc_...` tokens plus a copy-ready Google Apps Script that
 * keeps the CAS password in the user's own Google account. Both panels stay
 * mounted (toggled by `hidden`) so switching tabs keeps the selected file and
 * an unrevealed token.
 *
 * Props:
 *   open               — boolean
 *   initialFile        — optional File to pre-load (e.g. dropped on ImportStrip)
 *   hasCasInvestments  — collapse the guide once the user has CAS holdings
 *   onClose            — fn()
 *   onImported         — fn(result) after a successful import
 *   onStatus           — fn({ state, message, summary }) for the page status strip
 */
export default function CasDropZone({
  open,
  initialFile,
  hasCasInvestments = false,
  onClose,
  onImported,
  onStatus,
}) {
  const { user, isDemo } = useAuth()

  const [mode, setMode] = useState('upload')
  const [file, setFile] = useState(null)
  const [password, setPassword] = useState('')
  const [showPassword, setShowPassword] = useState(false)
  const [dragging, setDragging] = useState(false)
  const [uploading, setUploading] = useState(false)
  const [result, setResult] = useState(null)
  const [error, setError] = useState(null)
  const [warning, setWarning] = useState(null)
  const [cooldown, setCooldown] = useState(0)
  const [cooldownMinutes, setCooldownMinutes] = useState(null)
  const [guideOpen, setGuideOpen] = useState(!hasCasInvestments)

  const inputRef = useRef(null)
  const wasOpen = useRef(false)
  const deadlineRef = useRef(null)
  const notifiedRef = useRef(false)

  const passwordId = useId()

  const cooldownActive = cooldown > 0
  const cooldownWindowMinutes = cooldownMinutes ?? DEFAULT_COOLDOWN_MINUTES

  /**
   * Begin a cooldown that ends at a fixed wall-clock deadline. The countdown
   * reads that deadline on every tick, so background-tab throttling cannot
   * make it drift.
   */
  const startCooldown = useCallback(seconds => {
    if (seconds > 0) {
      deadlineRef.current = Date.now() + seconds * 1000
      setCooldown(Math.ceil(seconds))
    } else {
      deadlineRef.current = null
      setCooldown(0)
    }
  }, [])

  const reset = useCallback(() => {
    setMode('upload')
    setFile(null)
    setPassword('')
    setShowPassword(false)
    setDragging(false)
    setUploading(false)
    setResult(null)
    setError(null)
    setWarning(null)
  }, [])

  const acceptFile = useCallback(async candidate => {
    if (!candidate) return
    setError(null)
    setWarning(null)
    if (!candidate.name.toLowerCase().endsWith('.pdf')) {
      setFile(null)
      setError('Only PDF files are supported.')
      return
    }
    if (candidate.size > MAX_FILE_BYTES) {
      setFile(null)
      setError('File is too large (max 20 MB).')
      return
    }
    const inspection = await inspectCasPdf(candidate)
    if (!inspection.valid) {
      setFile(null)
      setError(inspection.error)
      return
    }
    setFile(candidate)
    setWarning(inspection.warning || null)
  }, [])

  // Reset on each open, but not when props change while it is already open.
  useEffect(() => {
    if (open && !wasOpen.current) {
      reset()
      setGuideOpen(!hasCasInvestments)
    }
    wasOpen.current = open
  }, [open, hasCasInvestments, reset])

  // Pre-flight a file dropped on the ImportStrip before the dialog opened.
  useEffect(() => {
    if (open && initialFile) acceptFile(initialFile)
  }, [open, initialFile, acceptFile])

  // Best-effort cooldown lookup; 401/demo failures simply leave it at zero.
  useEffect(() => {
    if (!open) return undefined
    deadlineRef.current = null
    setCooldown(0)
    setCooldownMinutes(null)
    if (isDemo) return undefined
    let cancelled = false
    profileApi
      .getCasImportStatus()
      .then(status => {
        if (cancelled) return
        const minutes = Number(status?.cooldownMinutes)
        if (Number.isFinite(minutes) && minutes > 0) setCooldownMinutes(minutes)
        const remaining = Number(status?.cooldownRemainingSeconds)
        if (remaining > 0) {
          const nextAllowedAt = status?.nextAllowedAt
            ? new Date(status.nextAllowedAt).getTime()
            : Number.NaN
          if (Number.isFinite(nextAllowedAt) && nextAllowedAt > Date.now()) {
            deadlineRef.current = nextAllowedAt
            setCooldown(Math.ceil((nextAllowedAt - Date.now()) / 1000))
          } else {
            startCooldown(remaining)
          }
        }
      })
      .catch(() => {
        // Status is advisory only — importing still reports the real state.
      })
    return () => {
      cancelled = true
    }
  }, [open, isDemo, startCooldown])

  // Live countdown while the cooldown is active; always anchored to the
  // deadline so throttled background tabs catch up instead of drifting.
  useEffect(() => {
    if (!open || !cooldownActive || !deadlineRef.current) return undefined
    const tick = () => {
      const remainingMillis = deadlineRef.current - Date.now()
      if (remainingMillis <= 0) {
        deadlineRef.current = null
        setCooldown(0)
      } else {
        setCooldown(Math.ceil(remainingMillis / 1000))
      }
    }
    tick()
    const timer = window.setInterval(tick, 1000)
    return () => window.clearInterval(timer)
  }, [open, cooldownActive])

  const handleClose = () => {
    // Report the finished import even when the user dismisses the success
    // screen via Esc / backdrop / ✕ — otherwise the portfolio stays stale.
    // `notifiedRef` makes sure a single import notifies at most once.
    if (result && !notifiedRef.current) {
      notifiedRef.current = true
      onImported?.(result)
    }
    reset()
    onClose()
  }

  const handleDrop = event => {
    event.preventDefault()
    setDragging(false)
    acceptFile(event.dataTransfer.files?.[0])
  }

  const handleDragOver = event => {
    event.preventDefault()
    setDragging(true)
  }

  const handleFileInput = event => {
    const input = event.target
    acceptFile(input.files?.[0])
    input.value = ''
  }

  const clearFile = () => {
    setFile(null)
    setWarning(null)
    setError(null)
  }

  const handleImport = async event => {
    event.preventDefault()
    if (cooldownActive) {
      setError(
        `CAS import is limited to once every ${cooldownWindowMinutes} minutes. Next import available in ${formatCountdown(cooldown)}.`,
      )
      return
    }
    if (!file) {
      setError('Choose a CAS PDF to import first.')
      return
    }
    if (!password.trim()) {
      setError('Enter the CAS password — usually your PAN in UPPERCASE.')
      return
    }

    setUploading(true)
    setError(null)
    onStatus?.({ state: 'uploading', message: 'Uploading your CAS PDF…' })

    try {
      const imported = await profileApi.importCAS(file, password.trim())
      setPassword('')
      notifiedRef.current = false
      setResult(imported)
      const summary = `${(imported.schemesImported || 0) + (imported.schemesUpdated || 0)} schemes, ${imported.transactionsAdded || 0} transactions`
      onStatus?.({
        state: imported.warnings?.length > 0 ? 'partial' : 'success',
        summary,
      })
    } catch (importError) {
      const httpStatus = importError.response?.status
      const body = importError.response?.data
      if (httpStatus === 429) {
        // Retry-After header and body agree; body is easier to parse.
        const retryAfter = Number(
          body?.retryAfterSeconds ?? importError.response?.headers?.['retry-after'],
        )
        const seconds = Number.isFinite(retryAfter) && retryAfter > 0 ? Math.ceil(retryAfter) : 60
        startCooldown(seconds)
        setError(null)
        const message =
          body?.error ||
          `CAS import is limited to once every ${cooldownWindowMinutes} minutes. Next import available in ${formatCountdown(seconds)}.`
        onStatus?.({ state: 'cooldown', message })
      } else {
        const message =
          body?.error || body?.message || 'Import failed. Check the password or try again.'
        setError(message)
        onStatus?.({ state: 'error', message })
      }
    } finally {
      setUploading(false)
    }
  }

  if (!open) return null

  const uploadPanel = (
    <form className="cas-upload" onSubmit={handleImport} noValidate>
      {cooldownActive ? (
        <div className="cas-notice cas-notice--warning" role="status" aria-live="polite">
          <Badge variant="warning">Cooldown</Badge>
          <p>
            CAS import is limited to once every {cooldownWindowMinutes} minutes. Next import
            available in {formatCountdown(cooldown)}.
          </p>
        </div>
      ) : null}

      <div
        id="cas-dropzone"
        className="cas-dropzone"
        data-dragging={dragging ? 'true' : undefined}
        data-has-file={file ? 'true' : undefined}
        onDrop={handleDrop}
        onDragOver={handleDragOver}
        onDragLeave={() => setDragging(false)}
      >
        <input
          ref={inputRef}
          type="file"
          accept="application/pdf,.pdf"
          className="sr-only"
          onChange={handleFileInput}
          tabIndex={-1}
          aria-hidden="true"
        />

        {file ? (
          <div className="cas-dropzone__file">
            <span className="cas-dropzone__file-icon" aria-hidden="true">
              <CheckIcon />
            </span>
            <span className="cas-dropzone__filename">{file.name}</span>
            <span className="cas-dropzone__size">{(file.size / 1024).toFixed(1)} KB</span>
            <Button variant="ghost" size="sm" onClick={clearFile} disabled={uploading}>
              Remove file
            </Button>
          </div>
        ) : (
          <button
            type="button"
            className="cas-dropzone__browse"
            onClick={() => inputRef.current?.click()}
          >
            <UploadIcon />
            <span className="cas-dropzone__title">
              {dragging ? 'Drop it here' : 'Drop your CAS PDF here'}
            </span>
            <span className="cas-dropzone__hint">
              or <span className="cas-dropzone__link">click to browse</span> · CAMS and KFintech
              PDFs · max 20 MB
            </span>
          </button>
        )}
      </div>

      {warning ? (
        <div className="cas-notice cas-notice--warning" role="status">
          <Badge variant="warning">Check</Badge>
          <p>{warning}</p>
        </div>
      ) : null}

      {error ? (
        <div className="cas-notice cas-notice--error" role="alert">
          <p>{error}</p>
        </div>
      ) : null}

      <Field
        className="cas-password"
        label="CAS password"
        htmlFor={passwordId}
        required
        help="Usually your PAN in UPPERCASE. Used only for parsing, never stored."
      >
        <div className="field__control">
          <input
            id={passwordId}
            className="field__input zerodha-secret__input"
            type={showPassword ? 'text' : 'password'}
            value={password}
            onChange={event => setPassword(event.target.value)}
            placeholder="Your PAN in UPPERCASE (e.g. ABCDE1234F)"
            autoComplete="off"
            spellCheck={false}
          />
          <button
            type="button"
            className="zerodha-secret__toggle"
            aria-label={showPassword ? 'Hide CAS password' : 'Show CAS password'}
            aria-pressed={showPassword}
            onClick={() => setShowPassword(current => !current)}
          >
            {showPassword ? 'Hide' : 'Show'}
          </button>
        </div>
      </Field>

      <CasGenerationGuide
        open={guideOpen}
        onToggle={() => setGuideOpen(current => !current)}
        email={user?.email}
      />

      <div className="modal-footer">
        <Button variant="ghost" onClick={handleClose} disabled={uploading}>
          Cancel
        </Button>
        <Button
          id="cas-import-btn"
          type="submit"
          loading={uploading}
          disabled={uploading || !file || cooldownActive}
        >
          Import
        </Button>
      </div>
    </form>
  )

  const successPanel = result ? (
    <div className="cas-result">
      <div className="cas-result__banner" role="status">
        <span className="cas-result__icon" aria-hidden="true">
          <CheckIcon />
        </span>
        <div>
          <div className="cas-result__title">Import successful</div>
          <div className="cas-result__meta">
            {[result.fileType, result.investorName].filter(Boolean).join(' • ') || 'CAS statement'}
          </div>
        </div>
      </div>

      <div className="cas-result__grid">
        {[
          ['Schemes imported', result.schemesImported],
          ['Schemes updated', result.schemesUpdated],
          ['Transactions added', result.transactionsAdded],
          ['Duplicates skipped', result.transactionsSkipped],
        ].map(([label, value]) => (
          <div className="cas-result__stat" key={label}>
            <div className="cas-result__stat-value">{value ?? 0}</div>
            <div className="cas-result__stat-label">{label}</div>
          </div>
        ))}
      </div>

      {result.warnings?.length > 0 ? (
        <div className="cas-result__warnings" role="note">
          {result.warnings.length} warning{result.warnings.length === 1 ? '' : 's'}:
          <ul>
            {result.warnings.slice(0, 3).map(item => (
              <li key={item}>{item}</li>
            ))}
            {result.warnings.length > 3 ? <li>…and {result.warnings.length - 3} more</li> : null}
          </ul>
        </div>
      ) : null}

      <div className="modal-footer">
        <Button onClick={handleClose}>Done</Button>
      </div>
    </div>
  ) : null

  return (
    <Modal open={open} onClose={handleClose} title="Import CAS PDF" size="wide">
      {successPanel || (
        <>
          <div className="cas-modal__modes">
            <SegmentedControl
              options={MODE_OPTIONS}
              value={mode}
              onChange={setMode}
              ariaLabel="CAS import mode"
            />
          </div>
          <div className="cas-modal__mode-panel" hidden={mode !== 'upload'}>
            {uploadPanel}
          </div>
          <div className="cas-modal__mode-panel" hidden={mode !== 'auto'}>
            <CasAutoSyncPanel active={mode === 'auto'} isDemo={isDemo} onClose={handleClose} />
          </div>
        </>
      )}
    </Modal>
  )
}
