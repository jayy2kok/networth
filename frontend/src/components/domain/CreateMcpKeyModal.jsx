import { useEffect, useId, useState } from 'react'
import Button from '../ui/Button'
import DatePicker from '../ui/DatePicker'
import FilterChip from '../ui/FilterChip'
import Input from '../ui/Input'
import Modal from '../common/Modal'
import './domain.css'

const SCOPES = [
  { value: 'financial:summary', label: 'Financial summary' },
  { value: 'portfolio:read', label: 'Portfolio read' },
  { value: 'history:read', label: 'History read' },
  { value: 'budget:read', label: 'Budget read' },
]

function defaultExpiryDate() {
  const date = new Date()
  date.setDate(date.getDate() + 90)
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${date.getFullYear()}-${month}-${day}`
}

function secretOf(createdKey) {
  if (!createdKey) return ''
  if (typeof createdKey === 'string') return createdKey
  return createdKey.plaintextKey || ''
}

/**
 * CreateMcpKeyModal — label, scopes and expiry, then the show-once secret with
 * a copy action (design.md §9.2/§11.9). The parent owns the API call; pass the
 * created key back through `createdKey` to reveal the secret.
 */
export default function CreateMcpKeyModal({
  open,
  onClose,
  onCreate,
  creating = false,
  error,
  createdKey,
}) {
  const [label, setLabel] = useState('')
  const [scopes, setScopes] = useState(['financial:summary'])
  const [expiresOn, setExpiresOn] = useState(defaultExpiryDate)
  const [errors, setErrors] = useState({})
  const [copied, setCopied] = useState(false)
  const [copyFailed, setCopyFailed] = useState(false)
  const scopesLabelId = useId()

  const secret = secretOf(createdKey)

  useEffect(() => {
    if (!open) return
    setLabel('')
    setScopes(['financial:summary'])
    setExpiresOn(defaultExpiryDate())
    setErrors({})
    setCopied(false)
    setCopyFailed(false)
  }, [open])

  useEffect(() => {
    setCopied(false)
    setCopyFailed(false)
  }, [secret])

  const toggleScope = scope => {
    setScopes(current =>
      current.includes(scope) ? current.filter(value => value !== scope) : [...current, scope],
    )
    if (errors.scopes) setErrors(current => ({ ...current, scopes: undefined }))
  }

  const validate = () => {
    const next = {}
    if (!label.trim()) next.label = 'Enter a label so you can recognise this key.'
    if (scopes.length === 0) next.scopes = 'Choose at least one scope.'
    if (!expiresOn) next.expiresOn = 'Choose an expiry date.'
    setErrors(next)
    return Object.keys(next).length === 0
  }

  const handleSubmit = event => {
    event.preventDefault()
    if (!validate()) return
    onCreate?.({
      label: label.trim(),
      scopes,
      expiresAt: new Date(`${expiresOn}T23:59:59`).toISOString(),
    })
  }

  const copySecret = async () => {
    try {
      await navigator.clipboard.writeText(secret)
      setCopied(true)
      setCopyFailed(false)
    } catch {
      setCopied(false)
      setCopyFailed(true)
    }
  }

  return (
    <Modal open={open} title={secret ? 'Your new MCP key' : 'Create MCP key'} onClose={onClose}>
      {secret ? (
        <div className="mcp-secret">
          <p className="mcp-secret__warning">
            Copy this key now — it will not be shown again. Store it in your MCP client’s secret
            store.
          </p>
          <code className="mcp-secret__value">{secret}</code>
          <div className="mcp-secret__actions">
            <Button variant="secondary" onClick={copySecret}>
              {copied ? 'Copied' : 'Copy key'}
            </Button>
            {copied ? <span className="mcp-secret__copied">Copied to clipboard.</span> : null}
            {copyFailed ? (
              <span className="domain-form__field-error" role="alert">
                Copy failed. Select the key text and copy it manually.
              </span>
            ) : null}
          </div>
          <div className="modal-footer">
            <Button onClick={onClose}>Done</Button>
          </div>
        </div>
      ) : (
        <form onSubmit={handleSubmit} noValidate>
          <div className="form-grid">
            <div className="domain-form__full">
              <Input
                label="Label"
                required
                value={label}
                maxLength={80}
                onChange={event => {
                  setLabel(event.target.value)
                  if (errors.label) setErrors(current => ({ ...current, label: undefined }))
                }}
                error={errors.label}
                placeholder="e.g. Hermes"
                help="Shown only here, to tell your keys apart."
                autoComplete="off"
              />
            </div>

            <div className="domain-form__full domain-form__section">
              <span className="domain-form__section-title" id={scopesLabelId}>
                Scopes
              </span>
              <div className="domain-form__chip-row" role="group" aria-labelledby={scopesLabelId}>
                {SCOPES.map(scope => (
                  <FilterChip
                    key={scope.value}
                    active={scopes.includes(scope.value)}
                    onClick={() => toggleScope(scope.value)}
                  >
                    {scope.label}
                  </FilterChip>
                ))}
              </div>
              {errors.scopes ? (
                <span className="domain-form__field-error" role="alert">
                  {errors.scopes}
                </span>
              ) : null}
            </div>

            <div className="domain-form__full">
              <DatePicker
                label="Expires on"
                required
                value={expiresOn}
                min={new Date().toISOString().slice(0, 10)}
                onChange={event => {
                  setExpiresOn(event.target.value)
                  if (errors.expiresOn) setErrors(current => ({ ...current, expiresOn: undefined }))
                }}
                error={errors.expiresOn}
                help="Keys stop working after this date."
              />
            </div>
          </div>

          {error ? (
            <div className="domain-form__error" role="alert">
              {error}
            </div>
          ) : null}

          <div className="modal-footer">
            <Button variant="secondary" onClick={onClose} disabled={creating}>
              Cancel
            </Button>
            <Button type="submit" loading={creating} disabled={creating}>
              Create key
            </Button>
          </div>
        </form>
      )}
    </Modal>
  )
}
