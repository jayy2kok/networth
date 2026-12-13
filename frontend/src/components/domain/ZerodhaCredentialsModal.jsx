import { useEffect, useId, useRef, useState } from 'react'
import Badge from '../ui/Badge'
import Button from '../ui/Button'
import Field from '../ui/Field'
import Input from '../ui/Input'
import * as zerodhaApi from '../../services/zerodha'
import ModalForm from './ModalForm'
import './domain.css'

const NO_WHITESPACE = /\s/

/**
 * ZerodhaCredentialsModal — per-user Kite Connect API Key and Secret plus the
 * guided setup for creating a free Kite Personal app (design.md §11.4/§11.9).
 * This modal owns the save call; the parent supplies the initial status and
 * reacts to `onSaved(status)`.
 */
export default function ZerodhaCredentialsModal({
  open,
  onClose,
  onSaved,
  initialConfigured = false,
  showGuideByDefault = false,
  submitLabel = 'Save credentials',
  introMessage,
}) {
  const [apiKey, setApiKey] = useState('')
  const [apiSecret, setApiSecret] = useState('')
  const [showSecret, setShowSecret] = useState(false)
  const [errors, setErrors] = useState({})
  const [serverError, setServerError] = useState(null)
  const [submitting, setSubmitting] = useState(false)
  const [guideOpen, setGuideOpen] = useState(showGuideByDefault || !initialConfigured)
  const [copied, setCopied] = useState(false)
  const [copyFailed, setCopyFailed] = useState(false)

  const secretId = useId()
  const guideId = useId()
  const copyTimer = useRef(null)
  const wasOpen = useRef(false)

  const callbackUrl = zerodhaApi.getZerodhaCallbackUrl()

  // Reset the form each time the dialog opens (not on every prop change while
  // it is already open, e.g. when the parent updates the saved status).
  useEffect(() => {
    if (open && !wasOpen.current) {
      setApiKey('')
      setApiSecret('')
      setShowSecret(false)
      setErrors({})
      setServerError(null)
      setSubmitting(false)
      setGuideOpen(showGuideByDefault || !initialConfigured)
      setCopied(false)
      setCopyFailed(false)
    }
    wasOpen.current = open
  }, [open, showGuideByDefault, initialConfigured])

  useEffect(
    () => () => {
      if (copyTimer.current) window.clearTimeout(copyTimer.current)
    },
    [],
  )

  const validate = () => {
    const next = {}
    const key = apiKey.trim()
    const secret = apiSecret.trim()
    if (!key) next.apiKey = 'Enter your Kite API Key.'
    else if (NO_WHITESPACE.test(key)) next.apiKey = 'The API Key cannot contain spaces.'
    if (!secret) next.apiSecret = 'Enter your Kite API Secret.'
    else if (NO_WHITESPACE.test(secret)) next.apiSecret = 'The API Secret cannot contain spaces.'
    setErrors(next)
    return Object.keys(next).length === 0
  }

  const handleSubmit = async event => {
    event.preventDefault()
    if (!validate()) return
    setSubmitting(true)
    setServerError(null)
    try {
      const status = await zerodhaApi.saveZerodhaCredentials({
        apiKey: apiKey.trim(),
        apiSecret: apiSecret.trim(),
      })
      setSubmitting(false)
      onSaved?.(status)
    } catch (saveError) {
      setSubmitting(false)
      setServerError(
        saveError.response?.data?.error ||
          'Could not save your Zerodha credentials. Please try again.',
      )
    }
  }

  const copyCallbackUrl = async () => {
    if (copyTimer.current) window.clearTimeout(copyTimer.current)
    try {
      await navigator.clipboard.writeText(callbackUrl)
      setCopied(true)
      setCopyFailed(false)
      copyTimer.current = window.setTimeout(() => setCopied(false), 2000)
    } catch {
      setCopied(false)
      setCopyFailed(true)
    }
  }

  const updateField = setter => event => {
    const { value } = event.target
    setter(value)
    if (serverError) setServerError(null)
  }

  const keyError = errors.apiKey
  const secretError = errors.apiSecret

  return (
    <ModalForm
      open={open}
      title="Zerodha API credentials"
      onClose={onClose}
      onSubmit={handleSubmit}
      submitLabel={submitLabel}
      submitting={submitting}
      error={serverError}
      wide
    >
      {introMessage || !initialConfigured ? (
        <div className="zerodha-creds__intro" role="note">
          {introMessage ||
            'Zerodha restricts each Kite app to one trading account, so connect your own free Kite Personal app to sync your holdings.'}
        </div>
      ) : null}

      <div className="form-grid">
        <div className="domain-form__full">
          <Input
            label="API Key"
            required
            value={apiKey}
            onChange={updateField(setApiKey)}
            error={keyError}
            autoComplete="off"
            spellCheck={false}
            placeholder="e.g. 9abc12def34ghi56jkl78"
            help="Your Kite Connect API Key from developers.kite.trade (not your 6-character Zerodha Client ID like AB1234)."
          />
        </div>

        <div className="domain-form__full">
          <Field
            label="API Secret"
            htmlFor={secretId}
            required
            error={secretError}
            help="Encrypted on our server and never shown again after saving."
          >
            <div className="field__control">
              <input
                id={secretId}
                className="field__input zerodha-secret__input"
                type={showSecret ? 'text' : 'password'}
                value={apiSecret}
                onChange={updateField(setApiSecret)}
                autoComplete="new-password"
                spellCheck={false}
                aria-invalid={secretError ? 'true' : undefined}
                aria-describedby={secretError ? `${secretId}-error` : `${secretId}-help`}
              />
              <button
                type="button"
                className="zerodha-secret__toggle"
                aria-label={showSecret ? 'Hide API secret' : 'Show API secret'}
                aria-pressed={showSecret}
                onClick={() => setShowSecret(current => !current)}
              >
                {showSecret ? 'Hide' : 'Show'}
              </button>
            </div>
          </Field>
        </div>
      </div>

      <section className="zerodha-guide" aria-labelledby={`${guideId}-heading`}>
        <button
          type="button"
          className="zerodha-guide__toggle"
          aria-expanded={guideOpen}
          aria-controls={guideId}
          onClick={() => setGuideOpen(current => !current)}
        >
          <span className="zerodha-guide__heading" id={`${guideId}-heading`}>
            How to generate your Kite API Key &amp; Secret
          </span>
          <span className="zerodha-guide__chevron" aria-hidden="true">
            {guideOpen ? '−' : '+'}
          </span>
        </button>

        <div className="zerodha-guide__body" id={guideId} hidden={!guideOpen}>
          <div className="zerodha-guide__tier" role="note">
            <Badge variant="positive">Free</Badge>
            <p>
              <strong>Choose Personal (Free — ₹0/month).</strong> It supports portfolio holdings,
              mutual funds, and cash balance. The ₹500/month Connect plan only adds live WebSocket
              market data, which NetWorth does not use.
            </p>
          </div>

          <ol className="zerodha-guide__steps">
            <li>
              Open{' '}
              <a href="https://developers.kite.trade" target="_blank" rel="noopener noreferrer">
                developers.kite.trade
              </a>{' '}
              and sign in with your Zerodha account.
            </li>
            <li>
              Click <strong>Create new app</strong> and select <strong>Personal (Free)</strong>.
            </li>
            <li>
              Enter an <strong>App Name</strong> (for example, <strong>NetWorth</strong>) and your{' '}
              <strong>Zerodha Client ID</strong> — the 6-character ID you log into Kite with, like{' '}
              <code>AB1234</code>.
            </li>
            <li>
              <span>
                Paste this exact <strong>Redirect URL</strong> into the Kite form.
              </span>
              <div className="zerodha-guide__url-row">
                <code className="zerodha-guide__url">{callbackUrl}</code>
                <Button variant="secondary" size="sm" onClick={copyCallbackUrl} aria-live="polite">
                  {copied ? 'Copied' : 'Copy URL'}
                </Button>
              </div>
              {copyFailed ? (
                <span className="domain-form__field-error" role="alert">
                  Copy failed. Select the URL and copy it manually.
                </span>
              ) : null}
            </li>
            <li>
              Leave <strong>Postback URL</strong> blank, create the app, then open it to copy your{' '}
              <strong>API Key</strong> and <strong>API Secret</strong> into the form above.
            </li>
          </ol>
        </div>
      </section>
    </ModalForm>
  )
}
