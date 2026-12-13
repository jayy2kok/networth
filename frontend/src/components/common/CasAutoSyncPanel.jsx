import { useCallback, useEffect, useId, useRef, useState } from 'react'
import { getBackendOrigin } from '../../services/api'
import * as profileApi from '../../services/profile'
import { buildCasAutoSyncScript } from '../../utils/casAutoSyncScript'
import McpKeyRow from '../domain/McpKeyRow'
import Badge from '../ui/Badge'
import Button from '../ui/Button'
import Field from '../ui/Field'
import '../domain/domain.css'

function isLoopbackOrigin(origin) {
  try {
    const { hostname } = new URL(origin)
    return hostname === 'localhost' || hostname === '127.0.0.1' || hostname === '::1'
  } catch {
    return true
  }
}

/**
 * CasAutoSyncPanel — optional ₹0 Gmail auto-sync for CAS imports (design.md
 * §9.2/§11.4). Scoped `nwc_...` tokens, a copy-ready Google Apps Script that
 * keeps the CAS password in the user's own Google account, and per-token
 * revoke/delete. Rendered (and mounted, for state) inside the Auto-Sync tab of
 * CasDropZone; `active` gates the token fetch so the upload tab stays quiet.
 *
 * Props:
 *   active  — tab is selected (fetch tokens only while active)
 *   isDemo  — demo mode disables token creation/revoke
 *   onClose — fn() closes the modal
 */
export default function CasAutoSyncPanel({ active, isDemo, onClose }) {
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

  const copyTimer = useRef(null)
  const labelId = useId()

  const isCopied = key => copyFeedback.key === key && copyFeedback.ok
  const copyFailed = key => copyFeedback.key === key && !copyFeedback.ok

  // Tokens are only fetched on the auto tab; demo mode cannot create them.
  useEffect(() => {
    if (!active || isDemo) return undefined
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
  }, [active, isDemo, autoKeysVersion])

  useEffect(
    () => () => {
      if (copyTimer.current) window.clearTimeout(copyTimer.current)
    },
    [],
  )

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

  const handleCreateKeySubmit = event => {
    event.preventDefault()
    handleCreateKey()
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

  const backendOrigin = getBackendOrigin()
  const resolvedOrigin = backendOrigin || window.location.origin
  const casEndpoint = `${resolvedOrigin}/api/cas/import/auto`
  const backendIsLocal = !backendOrigin || isLoopbackOrigin(resolvedOrigin)
  const autoSyncScript = buildCasAutoSyncScript(casEndpoint)

  return (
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

      <form className="cas-auto__create" onSubmit={handleCreateKeySubmit} noValidate>
        <Field
          label="Token label"
          htmlFor={labelId}
          error={labelError}
          help="A name you will recognise later, for example Personal Gmail Auto-Sync."
        >
          <div className="cas-auto__create-row">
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
              aria-invalid={labelError ? 'true' : undefined}
              aria-describedby={labelError ? `${labelId}-error` : `${labelId}-help`}
            />
            <Button type="submit" loading={creatingKey} disabled={isDemo || creatingKey}>
              Create token
            </Button>
          </div>
        </Field>
      </form>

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
          Run <code>installWeeklyTrigger</code> once and approve the Gmail permission prompt. It
          schedules <code>importLatestCasPdf</code> weekly (you can switch it to daily in Apps
          Script if you prefer).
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
        <Button variant="ghost" onClick={onClose}>
          Close
        </Button>
      </div>
    </div>
  )
}
