import { useCallback, useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { useUser } from '../hooks/useUser'
import { useTheme } from '../hooks/useTheme'
import { useAuth } from '../context/AuthContext'
import { useToast } from '../components/ui/Toast'
import * as userApi from '../services/user'
import {
  Badge,
  Button,
  ConfirmDialog,
  CurrencySelect,
  DatePicker,
  EmptyState,
  ErrorState,
  Field,
  Input,
  Modal,
  SegmentedControl,
  Skeleton,
  Switch,
  Table,
} from '../components'
import './SettingsPage.css'

const REDUCED_MOTION_KEY = 'nw-reduced-motion'
const THEME_SETTING_KEY = 'nw-theme'
const MCP_SCOPES = ['financial:summary', 'portfolio:read', 'history:read', 'budget:read']
const KEY_EXPIRY_OPTIONS = [
  { value: 30, label: '30 days' },
  { value: 90, label: '90 days' },
  { value: 180, label: '180 days' },
]

function getThemeSetting() {
  try {
    const saved = localStorage.getItem(THEME_SETTING_KEY)
    if (saved === 'light' || saved === 'dark' || saved === 'system') return saved
  } catch {
    /* storage blocked */
  }
  return 'system'
}

/**
 * Applies a Light/Dark/System preference without changing the useTheme
 * contract: Light/Dark go through setTheme; System removes the persisted key
 * and follows prefers-color-scheme (so useTheme's fallback takes over).
 */
function useThemeSetting() {
  const { setTheme } = useTheme()
  const [setting, setSettingState] = useState(getThemeSetting)

  const apply = useCallback(
    next => {
      setSettingState(next)
      const media = window.matchMedia?.('(prefers-color-scheme: dark)')
      if (next === 'system') {
        setTheme(media?.matches ? 'dark' : 'light')
        try {
          // setTheme persists the resolved mode; System must stay unpersisted
          // so the next load derives from the OS again.
          localStorage.removeItem(THEME_SETTING_KEY)
        } catch {
          /* storage blocked */
        }
      } else {
        setTheme(next)
      }
    },
    [setTheme],
  )

  useEffect(() => {
    if (setting !== 'system') return undefined
    const media = window.matchMedia?.('(prefers-color-scheme: dark)')
    const follow = () => apply('system')
    media?.addEventListener('change', follow)
    return () => media?.removeEventListener('change', follow)
  }, [setting, apply])

  return [setting, apply]
}

function useReducedMotion() {
  const [enabled, setEnabledState] = useState(() => {
    try {
      return localStorage.getItem(REDUCED_MOTION_KEY) === 'true'
    } catch {
      return false
    }
  })

  useEffect(() => {
    if (enabled) {
      document.documentElement.setAttribute('data-reduced-motion', 'true')
    } else {
      document.documentElement.removeAttribute('data-reduced-motion')
    }
  }, [enabled])

  const setEnabled = useCallback(value => {
    setEnabledState(value)
    try {
      localStorage.setItem(REDUCED_MOTION_KEY, String(value))
    } catch {
      /* storage blocked */
    }
  }, [])

  return [enabled, setEnabled]
}

function formatDate(value) {
  if (!value) return '—'
  const date = new Date(value)
  return Number.isNaN(date.getTime())
    ? '—'
    : date.toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: 'numeric' })
}

export default function SettingsPage() {
  const { user, loading, reload } = useUser()
  const { logout } = useAuth()
  const { toast } = useToast()
  const [themeSetting, setThemeSetting] = useThemeSetting()
  const [reducedMotion, setReducedMotion] = useReducedMotion()

  const [form, setForm] = useState({
    dateOfBirth: '',
    currencyCode: 'INR',
    retirementAge: 60,
    expectedReturnRate: 12,
    inflationRate: 6,
  })
  const [validation, setValidation] = useState({})
  const [saving, setSaving] = useState(false)

  useEffect(() => {
    const settings = user?.settings
    if (settings) {
      setForm({
        dateOfBirth: settings.dateOfBirth ?? '',
        currencyCode: settings.currencyCode ?? 'INR',
        retirementAge: settings.retirementAge ?? 60,
        expectedReturnRate: settings.expectedReturnRate ?? 12,
        inflationRate: settings.inflationRate ?? 6,
      })
    }
  }, [user])

  const set = key => event => setForm(current => ({ ...current, [key]: event.target.value }))

  const validate = () => {
    const next = {}
    if (!form.dateOfBirth) next.dateOfBirth = 'Date of birth is required for FIRE maths.'
    else if (new Date(form.dateOfBirth) > new Date())
      next.dateOfBirth = 'Date of birth cannot be in the future.'
    const age = Number(form.retirementAge)
    if (!Number.isInteger(age) || age < 1 || age > 120) {
      next.retirementAge = 'Retirement age must be a whole number between 1 and 120.'
    }
    const returnRate = Number(form.expectedReturnRate)
    if (Number.isNaN(returnRate) || returnRate < 0 || returnRate > 100) {
      next.expectedReturnRate = 'Expected return must be between 0 and 100%.'
    }
    const inflation = Number(form.inflationRate)
    if (Number.isNaN(inflation) || inflation < 0 || inflation > 100) {
      next.inflationRate = 'Inflation must be between 0 and 100%.'
    }
    if (Number.isInteger(age) && age >= 1 && age <= 120 && form.dateOfBirth) {
      const birthYear = new Date(form.dateOfBirth).getFullYear()
      if (birthYear + age <= new Date().getFullYear()) {
        next.retirementAge = 'Retirement age is in the past relative to your date of birth.'
      }
    }
    setValidation(next)
    return Object.keys(next).length === 0
  }

  const save = async () => {
    if (!validate()) return
    setSaving(true)
    try {
      await userApi.updateSettings({
        ...(user?.settings || {}),
        dateOfBirth: form.dateOfBirth || null,
        currencyCode: form.currencyCode,
        retirementAge: Number(form.retirementAge),
        expectedReturnRate: Number(form.expectedReturnRate),
        inflationRate: Number(form.inflationRate),
      })
      await reload()
      toast('Settings saved', 'success')
    } catch (e) {
      toast(e.response?.data?.error || 'Failed to save settings', 'error')
    } finally {
      setSaving(false)
    }
  }

  if (loading) {
    return (
      <div className="settings-page">
        <Skeleton variant="title" />
        <Skeleton variant="card" />
        <Skeleton variant="card" />
      </div>
    )
  }

  return (
    <div className="settings-page">
      <div className="page-header">
        <div>
          <div className="page-title">Settings</div>
          <div className="page-meta">Financial profile, appearance and API access</div>
        </div>
      </div>

      <FinancialProfileSection
        form={form}
        validation={validation}
        saving={saving}
        set={set}
        onSave={save}
      />

      <AppearanceSection
        themeSetting={themeSetting}
        onThemeChange={setThemeSetting}
        reducedMotion={reducedMotion}
        onReducedMotionChange={setReducedMotion}
      />

      <McpKeysSection />

      <DataImportsSection />

      <SignOutSection onSignOut={logout} />
    </div>
  )
}

function FinancialProfileSection({ form, validation, saving, set, onSave }) {
  return (
    <section className="card" aria-labelledby="financial-profile-title">
      <div className="card-title" id="financial-profile-title">
        Financial profile
      </div>
      <div className="card-sub">
        These inputs drive your FIRE target, retirement countdown and currency display.
      </div>
      <div className="form-grid">
        <div className="form-field form-field--span2">
          <DatePicker
            label="Date of birth"
            id="settings-date-of-birth"
            value={form.dateOfBirth}
            onChange={set('dateOfBirth')}
            error={validation.dateOfBirth}
            max={new Date().toISOString().slice(0, 10)}
          />
        </div>
        <CurrencySelect
          id="settings-currency"
          label="Currency"
          value={form.currencyCode}
          onChange={value => set('currencyCode')({ target: { value } })}
        />
        <Input
          id="settings-retirement-age"
          label="Retirement age"
          type="number"
          min={1}
          max={120}
          value={form.retirementAge}
          onChange={set('retirementAge')}
          error={validation.retirementAge}
        />
        <Input
          id="settings-expected-return"
          label="Expected return"
          type="number"
          step="0.1"
          min={0}
          max={100}
          suffix="%"
          value={form.expectedReturnRate}
          onChange={set('expectedReturnRate')}
          error={validation.expectedReturnRate}
          help="Annual return you expect from your investments"
        />
        <Input
          id="settings-inflation"
          label="Inflation"
          type="number"
          step="0.1"
          min={0}
          max={100}
          suffix="%"
          value={form.inflationRate}
          onChange={set('inflationRate')}
          error={validation.inflationRate}
          help="Used to state FIRE and runway targets in today's money"
        />
      </div>
      <dl className="settings-formula-list">
        {[
          ['Real return', '(1 + return) ÷ (1 + inflation) − 1'],
          ['FIRE target', '25 × annual non-savings expenses'],
          ['Runway', 'Liquid assets ÷ monthly needs'],
        ].map(([term, formula]) => (
          <div key={term} className="settings-formula-item">
            <dt>{term}</dt>
            <dd>{formula}</dd>
          </div>
        ))}
      </dl>
      <div className="settings-actions">
        <Button onClick={onSave} loading={saving}>
          Save settings
        </Button>
      </div>
    </section>
  )
}

function AppearanceSection({ themeSetting, onThemeChange, reducedMotion, onReducedMotionChange }) {
  return (
    <section className="card" aria-labelledby="appearance-title">
      <div className="card-title" id="appearance-title">
        Appearance
      </div>
      <div className="card-sub">Theme and motion preferences for this device.</div>
      <div className="settings-row">
        <Field label="Theme" htmlFor="settings-theme">
          <SegmentedControl
            ariaLabel="Theme"
            options={[
              { value: 'light', label: 'Light' },
              { value: 'dark', label: 'Dark' },
              { value: 'system', label: 'System' },
            ]}
            value={themeSetting}
            onChange={onThemeChange}
          />
        </Field>
      </div>
      <div className="settings-row">
        <Switch
          id="settings-reduced-motion"
          checked={reducedMotion}
          onChange={onReducedMotionChange}
          label="Reduce motion"
        />
      </div>
    </section>
  )
}

function McpKeysSection() {
  const { toast } = useToast()
  const [keys, setKeys] = useState([])
  const [keysState, setKeysState] = useState('loading') // loading | ready | error
  const [createOpen, setCreateOpen] = useState(false)
  const [keyLabel, setKeyLabel] = useState('')
  const [expiryDays, setExpiryDays] = useState(90)
  const [creating, setCreating] = useState(false)
  const [createdSecret, setCreatedSecret] = useState(null)
  const [copied, setCopied] = useState(false)
  const [revokeTarget, setRevokeTarget] = useState(null)
  const [revoking, setRevoking] = useState(false)

  const loadKeys = useCallback(async () => {
    setKeysState('loading')
    try {
      setKeys(await userApi.listMcpKeys())
      setKeysState('ready')
    } catch {
      setKeysState('error')
    }
  }, [])

  useEffect(() => {
    loadKeys()
  }, [loadKeys])

  const closeCreate = () => {
    setCreateOpen(false)
    setCreatedSecret(null)
    setCopied(false)
    setKeyLabel('')
    setExpiryDays(90)
  }

  const createKey = async () => {
    setCreating(true)
    try {
      const expiresAt = new Date()
      expiresAt.setDate(expiresAt.getDate() + expiryDays)
      const result = await userApi.createMcpKey({
        label: keyLabel.trim(),
        scopes: MCP_SCOPES,
        expiresAt: expiresAt.toISOString(),
      })
      setCreatedSecret(result.plaintextKey)
      await loadKeys()
      toast('API key created', 'success')
    } catch (e) {
      toast(e.response?.data?.error || 'Failed to create key', 'error')
    } finally {
      setCreating(false)
    }
  }

  const copySecret = async () => {
    try {
      await navigator.clipboard.writeText(createdSecret)
      setCopied(true)
    } catch {
      /* clipboard blocked — the secret stays selectable in the modal */
    }
  }

  const revokeKey = async () => {
    setRevoking(true)
    try {
      await userApi.revokeMcpKey(revokeTarget.id)
      await loadKeys()
      toast(`Key "${revokeTarget.label}" revoked`, 'success')
      setRevokeTarget(null)
    } catch (e) {
      toast(e.response?.data?.error || 'Failed to revoke key', 'error')
    } finally {
      setRevoking(false)
    }
  }

  const columns = useMemo(
    () => [
      {
        key: 'label',
        header: 'Key',
        render: key => (
          <div className="settings-key-cell">
            <span className="settings-key-label">{key.label}</span>
            <span className="settings-key-id">{key.keyId}</span>
          </div>
        ),
      },
      {
        key: 'scopes',
        header: 'Scopes',
        render: key => (
          <div className="settings-key-scopes">
            {key.scopes.map(scope => (
              <Badge key={scope} variant="info">
                {scope}
              </Badge>
            ))}
          </div>
        ),
      },
      { key: 'createdAt', header: 'Created', render: key => formatDate(key.createdAt) },
      { key: 'expiresAt', header: 'Expires', render: key => formatDate(key.expiresAt) },
      {
        key: 'status',
        header: 'Status',
        align: 'right',
        render: key =>
          key.revokedAt ? (
            <Badge variant="negative">Revoked</Badge>
          ) : (
            <Button
              variant="ghost"
              size="sm"
              onClick={() => setRevokeTarget(key)}
              aria-label={`Revoke ${key.label}`}
            >
              Revoke
            </Button>
          ),
      },
    ],
    [],
  )

  return (
    <section className="card" aria-labelledby="mcp-keys-title">
      <div className="settings-section-header">
        <div>
          <div className="card-title" id="mcp-keys-title">
            MCP API keys
          </div>
          <div className="card-sub">
            Read-only keys for MCP clients such as Hermes. The secret is shown once at creation.
          </div>
        </div>
        <Button onClick={() => setCreateOpen(true)} disabled={keysState === 'error'}>
          Create key
        </Button>
      </div>

      {keysState === 'loading' && (
        <div className="settings-key-loading" aria-hidden="true">
          <Skeleton />
          <Skeleton />
          <Skeleton />
        </div>
      )}

      {keysState === 'error' && (
        <ErrorState
          title="Could not load API keys"
          message="The key list is unavailable right now."
          onRetry={loadKeys}
        />
      )}

      {keysState === 'ready' && (
        <Table
          columns={columns}
          rows={keys}
          rowKey="id"
          empty={
            <EmptyState
              icon="◇"
              title="No API keys yet"
              description="Create a key to connect an MCP client to your read-only financial data."
              action={
                <Button size="sm" onClick={() => setCreateOpen(true)}>
                  Create key
                </Button>
              }
            />
          }
        />
      )}

      {/* Create key */}
      <Modal open={createOpen} title="Create MCP API key" onClose={closeCreate}>
        {createdSecret ? (
          <div className="settings-secret">
            <p className="settings-secret__warning" role="alert">
              Copy this key now — it will not be shown again.
            </p>
            <code className="settings-secret__code">{createdSecret}</code>
            <div className="settings-secret__actions">
              <Button onClick={copySecret}>{copied ? 'Copied' : 'Copy key'}</Button>
              <Button variant="ghost" onClick={closeCreate}>
                Done
              </Button>
            </div>
          </div>
        ) : (
          <>
            <div className="settings-modal-form">
              <Input
                id="settings-key-label"
                label="Key label"
                value={keyLabel}
                onChange={e => setKeyLabel(e.target.value)}
                maxLength={80}
                required
                help="Name the client that will use this key, e.g. “Hermes laptop”"
              />
              <Field
                label="Expires"
                htmlFor="settings-key-expiry"
                help="Read-only scopes are fixed."
              >
                <select
                  id="settings-key-expiry"
                  className="field__select"
                  value={expiryDays}
                  onChange={e => setExpiryDays(Number(e.target.value))}
                >
                  {KEY_EXPIRY_OPTIONS.map(option => (
                    <option key={option.value} value={option.value}>
                      {option.label}
                    </option>
                  ))}
                </select>
              </Field>
            </div>
            <div className="settings-key-scopes settings-key-scopes--static">
              {MCP_SCOPES.map(scope => (
                <Badge key={scope} variant="info">
                  {scope}
                </Badge>
              ))}
            </div>
            <div className="settings-secret__actions">
              <Button onClick={createKey} loading={creating} disabled={!keyLabel.trim()}>
                Create key
              </Button>
              <Button variant="ghost" onClick={closeCreate} disabled={creating}>
                Cancel
              </Button>
            </div>
          </>
        )}
      </Modal>

      {/* Revoke confirmation */}
      <ConfirmDialog
        open={Boolean(revokeTarget)}
        title="Revoke API key?"
        message={`Clients using “${revokeTarget?.label}” will lose access immediately. This cannot be undone.`}
        confirmLabel="Revoke key"
        destructive
        busy={revoking}
        onConfirm={revokeKey}
        onCancel={() => setRevokeTarget(null)}
      />
    </section>
  )
}

function DataImportsSection() {
  return (
    <section className="card" aria-labelledby="data-imports-title">
      <div className="card-title" id="data-imports-title">
        Data &amp; imports
      </div>
      <div className="card-sub">
        Sync your Zerodha portfolio or import a CAS statement from the Investments page.
      </div>
      <Link to="/investments" className="settings-link">
        Open Investments imports
      </Link>
    </section>
  )
}

function SignOutSection({ onSignOut }) {
  return (
    <section className="card settings-signout">
      <div>
        <div className="card-title">Sign out</div>
        <div className="card-sub">Ends this session on this device.</div>
      </div>
      <Button variant="secondary" onClick={onSignOut}>
        Sign out
      </Button>
    </section>
  )
}
