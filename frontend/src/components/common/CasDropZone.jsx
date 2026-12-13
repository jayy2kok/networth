import { useCallback, useEffect, useId, useRef, useState } from 'react'
import { useAuth } from '../../context/AuthContext'
import { getBackendOrigin } from '../../services/api'
import * as profileApi from '../../services/profile'
import { buildCasAutoSyncScript } from '../../utils/casAutoSyncScript'
import { inspectCasPdf } from '../../utils/casPdfPreflight'
import McpKeyRow from '../domain/McpKeyRow'
import Badge from '../ui/Badge'
import Button from '../ui/Button'
import Field from '../ui/Field'
import SegmentedControl from '../ui/SegmentedControl'
import Modal from './Modal'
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

function isLoopbackOrigin(origin) {
  try {
    const { hostname } = new URL(origin)
    return hostname === 'localhost' || hostname === '127.0.0.1' || hostname === '::1'
  } catch {
    return true
  }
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
 * keeps the CAS password in the user's own Google account.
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
  const [guideOpen, setGuideOpen] = useState(!hasCasInvestments)

  const [autoKeys, setAutoKeys] = useState([])
  const [autoKeysLoading, setAutoKeysLoading] = useState(false)
  const [autoKeysError, setAutoKeysError] = useState(null)
  const [autoKeysVersion, setAutoKeysVersion] = useState(0)
  const [newLabel, setNewLabel] = useState('')
  const [labelError, setLabelError] = useState(null)
  const [creatingKey, setCreatingKey] = useState(false)
  const [createdToken, setCreatedToken] = useState(null)
  const [keyBusyId, setKeyBusyId] = useState(null)
  const [copyFeedback, setCopyFeedback] = useState({ key: null, ok: false })

  const inputRef = useRef(null)
  const wasOpen = useRef(false)
  const copyTimer = useRef(null)

  const passwordId = useId()
  const labelId = useId()
  const guideId = useId()

  const cooldownActive = cooldown > 0
  const isCopied = key => copyFeedback.key === key && copyFeedback.ok
  const copyFailed = key => copyFeedback.key === key && !copyFeedback.ok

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
    setAutoKeysError(null)
    setNewLabel('')
    setLabelError(null)
    setCreatedToken(null)
    setCopyFeedback({ key: null, ok: false })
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

  const copyText = useCallback(async (text, key) => {
    if (copyTimer.current) window.clearTimeout(copyTimer.current)
    try {
      await navigator.clipboard.writeText(text)
      setCopyFeedback({ key, ok: true })
      copyTimer.current = window.setTimeout(() => setCopyFeedback({ key: null, ok: false }), 2000)
    } catch {
      setCopyFeedback({ key, ok: false })
    }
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
    setCooldown(0)
    if (isDemo) return undefined
    let cancelled = false
    profileApi
      .getCasImportStatus()
      .then(status => {
        const remaining = Number(status?.cooldownRemainingSeconds)
        if (!cancelled && remaining > 0) setCooldown(Math.ceil(remaining))
      })
      .catch(() => {
        // Status is advisory only — importing still reports the real state.
      })
    return () => {
      cancelled = true
    }
  }, [open, isDemo])

  // Live countdown while the 10-minute cooldown is active.
  useEffect(() => {
    if (!open || !cooldownActive) return undefined
    const timer = window.setInterval(() => {
      setCooldown(current => (current > 0 ? current - 1 : 0))
    }, 1000)
    return () => window.clearInterval(timer)
  }, [open, cooldownActive])

  // Tokens are only needed on the auto-sync tab; demo mode cannot create them.
  useEffect(() => {
    if (!open || mode !== 'auto' || isDemo) return undefined
    let cancelled = false
    setAutoKeysLoading(true)
    setAutoKeysError(null)
    profileApi
      .listCasAutoKeys()
      .then(keys => {
        if (!cancelled) setAutoKeys(Array.isArray(keys) ? keys : [])
      })
      .catch(() => {
        if (!cancelled) setAutoKeysError('Could not load your auto-sync tokens. Try again shortly.')
      })
      .finally(() => {
        if (!cancelled) setAutoKeysLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [open, mode, isDemo, autoKeysVersion])

  useEffect(
    () => () => {
      if (copyTimer.current) window.clearTimeout(copyTimer.current)
    },
    [],
  )

  const handleClose = () => {
    if (copyTimer.current) window.clearTimeout(copyTimer.current)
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
        `CAS import is limited to once every ${DEFAULT_COOLDOWN_MINUTES} minutes. Next import available in ${formatCountdown(cooldown)}.`,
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
        setCooldown(seconds)
        setError(null)
        const message =
          body?.error ||
          `CAS import is limited to once every ${DEFAULT_COOLDOWN_MINUTES} minutes. Next import available in ${formatCountdown(seconds)}.`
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

  const handleCreateKey = async () => {
    const label = newLabel.trim()
    if (!label) {
      setLabelError('Enter a label so you can recognise this token later.')
      return
    }
    if (label.length > 80) {
      setLabelError('Use 80 characters or fewer.')
      return
    }
    setLabelError(null)
    setAutoKeysError(null)
    setCreatingKey(true)
    try {
      const created = await profileApi.createCasAutoKey({ label })
      setCreatedToken(created?.plaintextKey || null)
      setNewLabel('')
      setAutoKeysVersion(current => current + 1)
    } catch (createError) {
      setAutoKeysError(
        createError.response?.data?.error || 'Could not create the token. Please try again.',
      )
    } finally {
      setCreatingKey(false)
    }
  }

  const handleRevokeKey = async (key, permanent) => {
    setAutoKeysError(null)
    setKeyBusyId(key.id)
    try {
      await profileApi.revokeCasAutoKey(key.id, permanent)
      setAutoKeysVersion(current => current + 1)
    } catch (revokeError) {
      setAutoKeysError(
        revokeError.response?.data?.error || 'Could not update that token. Please try again.',
      )
    } finally {
      setKeyBusyId(null)
    }
  }

  if (!open) return null

  const backendOrigin = getBackendOrigin()
  const resolvedOrigin = backendOrigin || window.location.origin
  const casEndpoint = `${resolvedOrigin}/api/cas/import/auto`
  const backendIsLocal = !backendOrigin || isLoopbackOrigin(resolvedOrigin)
  const autoSyncScript = buildCasAutoSyncScript(casEndpoint)

  const emailCopyRow = user?.email ? (
    <span className="cas-guide__email-row">
      <code className="cas-guide__email">{user.email}</code>
      <Button
        variant="secondary"
        size="sm"
        onClick={() => copyText(user.email, 'email')}
        aria-live="polite"
      >
        {isCopied('email') ? 'Copied' : 'Copy email'}
      </Button>
    </span>
  ) : null

  const uploadPanel = (
    <form className="cas-upload" onSubmit={handleImport} noValidate>
      {cooldownActive ? (
        <div className="cas-notice cas-notice--warning" role="status" aria-live="polite">
          <Badge variant="warning">Cooldown</Badge>
          <p>
            CAS import is limited to once every {DEFAULT_COOLDOWN_MINUTES} minutes. Next import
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

      <section className="cas-guide" aria-labelledby={`${guideId}-heading`}>
        <button
          type="button"
          className="cas-guide__toggle"
          aria-expanded={guideOpen}
          aria-controls={guideId}
          onClick={() => setGuideOpen(current => !current)}
        >
          <span className="cas-guide__heading" id={`${guideId}-heading`}>
            How to generate &amp; import your CAS (Free)
          </span>
          <span className="cas-guide__chevron" aria-hidden="true">
            {guideOpen ? '−' : '+'}
          </span>
        </button>

        <div className="cas-guide__body" id={guideId} hidden={!guideOpen}>
          <div className="cas-guide__intro">
            <Badge variant="positive">Free</Badge>
            <p>
              CAMS and KFintech generate CAS PDFs for free, and NetWorth parses them with its own
              self-hosted parser — no paid aggregator or API subscription.
            </p>
          </div>

          <div className="cas-guide__methods">
            <article className="cas-guide__method">
              <h3 className="cas-guide__method-title">Method 1 — CAMS Mailback (Recommended)</h3>
              <ol className="cas-guide__steps">
                <li>
                  Open the{' '}
                  <a
                    href="https://www.camsonline.com/Investors/Statements/Consolidated-Account-Statement"
                    target="_blank"
                    rel="noopener noreferrer"
                  >
                    CAMS Consolidated Account Statement
                  </a>{' '}
                  page and request a mailback.
                </li>
                <li>
                  Select <strong>Detailed</strong> and{' '}
                  <strong>Specific Period → Since Inception</strong> so every transaction is
                  included.
                </li>
                <li>Send it to your registered email: {emailCopyRow}</li>
                <li>
                  The PDF password is your <strong>PAN in UPPERCASE</strong> (for example{' '}
                  <code>ABCDE1234F</code>).
                </li>
                <li>
                  Upload the <strong>original PDF attachment</strong> from the email — not a browser
                  “Print to PDF” copy, which can strip the encryption marker and break parsing.
                </li>
              </ol>
            </article>

            <article className="cas-guide__method">
              <h3 className="cas-guide__method-title">Method 2 — KFintech</h3>
              <ol className="cas-guide__steps">
                <li>
                  Open the{' '}
                  <a
                    href="https://mfs.kfintech.com/investor/General/ConsolidatedAccountStatement"
                    target="_blank"
                    rel="noopener noreferrer"
                  >
                    KFintech Consolidated Account Statement
                  </a>{' '}
                  page.
                </li>
                <li>
                  Choose the <strong>Detailed</strong> statement and the period{' '}
                  <strong>Since Inception</strong>.
                </li>
                <li>
                  Request the mailback to your registered email and open the attached PDF with your{' '}
                  <strong>PAN in UPPERCASE</strong>.
                </li>
                <li>Upload that original attachment here.</li>
              </ol>
            </article>
          </div>

          <div className="cas-guide__note">
            <strong>Re-importing is safe.</strong> Holdings merge in place, duplicate transactions
            are skipped, and NAVs refresh automatically every 6 hours.
          </div>
        </div>
      </section>

      {copyFailed('email') ? (
        <span className="domain-form__field-error" role="alert">
          Copy failed. Select the email address and copy it manually.
        </span>
      ) : null}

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

  const autoSyncPanel = (
    <div className="cas-auto">
      <div className="cas-notice cas-notice--info">
        <Badge variant="info">Optional</Badge>
        <p>
          Only set this up if you want hands-free monthly imports. Manual PDF import works without
          any of this.
        </p>
      </div>

      {isDemo ? (
        <div className="cas-notice cas-notice--warning" role="note">
          <p>Auto-sync tokens are disabled in demo mode.</p>
        </div>
      ) : null}

      {backendIsLocal ? (
        <div className="cas-notice cas-notice--warning" role="note">
          <p>
            Google Apps Script runs in Google’s cloud and cannot reach a local backend. Deploy
            NetWorth at a public URL (or set <code>VITE_API_BASE_URL</code>) and update the endpoint
            in the script before it can import. You can still create a token and copy the script
            now.
          </p>
        </div>
      ) : null}

      <h3 className="cas-section-title">1. Create a scoped token</h3>
      <p className="cas-section-help">
        This token can only trigger CAS imports — it cannot read your portfolio or change anything
        else. Revoke it at any time.
      </p>

      <div className="cas-auto__create">
        <Field
          label="Token label"
          htmlFor={labelId}
          error={labelError}
          help="A name you will recognise later, for example Personal Gmail Auto-Sync."
        >
          <input
            id={labelId}
            className="field__input"
            value={newLabel}
            maxLength={80}
            placeholder="Personal Gmail Auto-Sync"
            onChange={event => {
              setNewLabel(event.target.value)
              if (labelError) setLabelError(null)
            }}
            disabled={isDemo || creatingKey}
            autoComplete="off"
          />
        </Field>
        <Button onClick={handleCreateKey} loading={creatingKey} disabled={isDemo || creatingKey}>
          Create token
        </Button>
      </div>

      {createdToken ? (
        <div className="mcp-secret" role="status">
          <div className="mcp-secret__warning">
            Copy this token now — it is shown only once. Keep it in your Apps Script properties,
            never in NetWorth.
          </div>
          <code className="mcp-secret__value">{createdToken}</code>
          <div className="mcp-secret__actions">
            <Button variant="secondary" size="sm" onClick={() => copyText(createdToken, 'token')}>
              {isCopied('token') ? 'Copied' : 'Copy token'}
            </Button>
            <Button variant="ghost" size="sm" onClick={() => setCreatedToken(null)}>
              Hide
            </Button>
            {copyFailed('token') ? (
              <span className="mcp-secret__copied" role="alert">
                Copy failed — select the token and copy it manually.
              </span>
            ) : null}
          </div>
        </div>
      ) : null}

      {autoKeysError ? (
        <div className="cas-notice cas-notice--error" role="alert">
          <p>{autoKeysError}</p>
        </div>
      ) : null}

      {autoKeysLoading ? (
        <p className="cas-section-help">Loading your tokens…</p>
      ) : autoKeys.length > 0 ? (
        <div className="cas-auto__keys" aria-label="Auto-sync tokens">
          {autoKeys.map(key => (
            <McpKeyRow
              key={key.id}
              apiKey={key}
              revoking={keyBusyId === key.id}
              deleting={keyBusyId === key.id}
              onRevoke={isDemo ? undefined : target => handleRevokeKey(target, false)}
              onDelete={isDemo ? undefined : target => handleRevokeKey(target, true)}
            />
          ))}
        </div>
      ) : (
        !isDemo && <p className="cas-section-help">No auto-sync tokens yet.</p>
      )}

      <h3 className="cas-section-title">2. Paste the script into Google Apps Script</h3>
      <ol className="cas-steps">
        <li>
          Open{' '}
          <a href="https://script.google.com" target="_blank" rel="noopener noreferrer">
            script.google.com
          </a>
          , create a new project, and replace its code with the script below.
        </li>
        <li>
          Under <strong>Project Settings → Script Properties</strong>, add <code>CAS_TOKEN</code>{' '}
          (the token above) and <code>CAS_PASSWORD</code> (your PAN in UPPERCASE). They stay in your
          Google account; NetWorth never stores them.
        </li>
        <li>
          Run <code>installDailyTrigger</code> once and approve the Gmail permission prompt. It
          schedules <code>importLatestCasPdf</code> daily.
        </li>
        <li>
          Run <code>importLatestCasPdf</code> once to test. Emails are labelled{' '}
          <code>NetWorth/CAS-Imported</code> only after a successful <code>200</code> import, so
          failures retry on the next run.
        </li>
      </ol>

      <div className="cas-script">
        <div className="cas-script__header">
          <span className="cas-script__name">casAutoSync.gs</span>
          <Button variant="secondary" size="sm" onClick={() => copyText(autoSyncScript, 'script')}>
            {isCopied('script') ? 'Copied' : 'Copy script'}
          </Button>
        </div>
        <pre className="cas-script__code">
          <code>{autoSyncScript}</code>
        </pre>
      </div>
      <p className="cas-section-help">
        Posts to <code>{casEndpoint}</code>
      </p>
      {copyFailed('script') ? (
        <span className="domain-form__field-error" role="alert">
          Copy failed. Select the script and copy it manually.
        </span>
      ) : null}

      <div className="modal-footer">
        <Button variant="ghost" onClick={handleClose}>
          Close
        </Button>
      </div>
    </div>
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
        <Button
          onClick={() => {
            onImported?.(result)
            handleClose()
          }}
        >
          Done
        </Button>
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
          {mode === 'upload' ? uploadPanel : autoSyncPanel}
        </>
      )}
    </Modal>
  )
}
