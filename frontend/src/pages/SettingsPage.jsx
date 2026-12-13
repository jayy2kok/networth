import { useCallback, useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { useUser } from '../hooks/useUser'
import { useTheme } from '../hooks/useTheme'
import { useAuth } from '../context/AuthContext'
import { useToast } from '../components/ui/Toast'
import * as userApi from '../services/user'
import * as zerodhaApi from '../services/zerodha'
import { invalidateFinancialData } from '../hooks/useSharedFinancialData'
import {
  Badge,
  Button,
  ConfirmDialog,
  CreateMcpKeyModal,
  CurrencySelect,
  DatePicker,
  EmptyState,
  ErrorState,
  Input,
  McpKeyRow,
  SegmentedControl,
  Skeleton,
  Switch,
  ZerodhaCredentialsModal,
} from '../components'
import { formatDay } from '../components/domain/formatDates'
import './SettingsPage.css'

const REDUCED_MOTION_KEY = 'nw-reduced-motion'
const REDUCED_MOTION_EVENT = 'nw-reduced-motion-change'

/**
 * Reduced-motion preference. main.jsx owns applying the effect globally; this
 * hook only persists the choice and broadcasts it, so the toggle works from
 * anywhere and survives reloads (review-c D2).
 */
function useReducedMotion() {
  const [enabled, setEnabledState] = useState(() => {
    try {
      return localStorage.getItem(REDUCED_MOTION_KEY) === 'true'
    } catch {
      return false
    }
  })

  const setEnabled = useCallback(value => {
    setEnabledState(value)
    try {
      localStorage.setItem(REDUCED_MOTION_KEY, String(value))
    } catch {
      /* storage blocked */
    }
    window.dispatchEvent(new CustomEvent(REDUCED_MOTION_EVENT, { detail: { enabled: value } }))
  }, [])

  return [enabled, setEnabled]
}

const DEFAULT_SETTINGS = {
  dateOfBirth: '',
  currencyCode: 'INR',
  retirementAge: 60,
  expectedReturnRate: 12,
  inflationRate: 6,
}

export default function SettingsPage() {
  const { user, loading, reload } = useUser()
  const { logout } = useAuth()
  const { toast } = useToast()
  const [reducedMotion, setReducedMotion] = useReducedMotion()

  const [form, setForm] = useState(DEFAULT_SETTINGS)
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

  const settings = user?.settings
  const dirty = useMemo(
    () =>
      form.dateOfBirth !== (settings?.dateOfBirth ?? '') ||
      form.currencyCode !== (settings?.currencyCode ?? 'INR') ||
      Number(form.retirementAge) !== Number(settings?.retirementAge ?? 60) ||
      Number(form.expectedReturnRate) !== Number(settings?.expectedReturnRate ?? 12) ||
      Number(form.inflationRate) !== Number(settings?.inflationRate ?? 6),
    [form, settings],
  )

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

  const cancel = () => {
    setForm({
      dateOfBirth: settings?.dateOfBirth ?? '',
      currencyCode: settings?.currencyCode ?? 'INR',
      retirementAge: settings?.retirementAge ?? 60,
      expectedReturnRate: settings?.expectedReturnRate ?? 12,
      inflationRate: settings?.inflationRate ?? 6,
    })
    setValidation({})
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
      // Settings feed the dashboard summary (FIRE maths, age, runway), so the
      // cached summary and profile must refetch right after a save.
      await invalidateFinancialData()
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
      <FinancialProfileSection
        form={form}
        validation={validation}
        saving={saving}
        dirty={dirty}
        set={set}
        onSave={save}
        onCancel={cancel}
      />

      <AppearanceSection reducedMotion={reducedMotion} onReducedMotionChange={setReducedMotion} />

      <McpKeysSection />

      <ZerodhaIntegrationSection />

      <DataImportsSection />

      <SignOutSection onSignOut={logout} />
    </div>
  )
}

function FinancialProfileSection({ form, validation, saving, dirty, set, onSave, onCancel }) {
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
        <Button onClick={onSave} loading={saving} disabled={!dirty}>
          {saving ? 'Saving…' : 'Save settings'}
        </Button>
        <Button variant="ghost" onClick={onCancel} disabled={!dirty || saving}>
          Cancel
        </Button>
      </div>
    </section>
  )
}

function AppearanceSection({ reducedMotion, onReducedMotionChange }) {
  const { theme, setTheme } = useTheme()

  return (
    <section className="card" aria-labelledby="appearance-title">
      <div className="card-title" id="appearance-title">
        Appearance
      </div>
      <div className="card-sub">Theme and motion preferences for this device.</div>
      <div className="settings-theme-row">
        <span className="field__label" id="settings-theme-label">
          Theme
        </span>
        <div
          id="settings-theme"
          className="settings-theme-row__control"
          role="group"
          aria-labelledby="settings-theme-label"
        >
          <SegmentedControl
            ariaLabel="Theme"
            options={[
              { value: 'light', label: 'Light' },
              { value: 'dark', label: 'Dark' },
              { value: 'system', label: 'System' },
            ]}
            value={theme}
            onChange={setTheme}
          />
        </div>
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
  const { isDemo } = useAuth()
  const { toast } = useToast()
  const [keys, setKeys] = useState([])
  const [keysState, setKeysState] = useState('loading') // loading | ready | error
  const [createOpen, setCreateOpen] = useState(false)
  const [creating, setCreating] = useState(false)
  const [createError, setCreateError] = useState(null)
  const [createdKey, setCreatedKey] = useState(null)
  const [revokeTarget, setRevokeTarget] = useState(null)
  const [revoking, setRevoking] = useState(false)
  const [deleteTarget, setDeleteTarget] = useState(null)
  const [deleting, setDeleting] = useState(false)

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
    setCreateError(null)
    setCreatedKey(null)
  }

  const createKey = async payload => {
    setCreating(true)
    setCreateError(null)
    try {
      const result = await userApi.createMcpKey(payload)
      setCreatedKey(result)
      await loadKeys()
      toast('API key created', 'success')
    } catch (e) {
      const message = e.response?.data?.error || 'Failed to create key'
      setCreateError(message)
      toast(message, 'error')
    } finally {
      setCreating(false)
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

  const deleteKey = async () => {
    setDeleting(true)
    try {
      await userApi.deleteMcpKey(deleteTarget.id)
      await loadKeys()
      toast(`Key "${deleteTarget.label}" deleted`, 'success')
      setDeleteTarget(null)
    } catch (e) {
      toast(e.response?.data?.error || 'Failed to delete key', 'error')
    } finally {
      setDeleting(false)
    }
  }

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
        <Button
          onClick={() => setCreateOpen(true)}
          disabled={keysState === 'error' || isDemo}
          title={isDemo ? 'Disabled in demo mode' : undefined}
        >
          Create key
        </Button>
      </div>

      {isDemo ? (
        <div className="demo-notice" role="note">
          MCP API key management is disabled in the demo account. Sign in with Google to create
          keys.
        </div>
      ) : null}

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

      {keysState === 'ready' &&
        (keys.length === 0 ? (
          <EmptyState
            icon="◇"
            title="No API keys yet"
            description={
              isDemo
                ? 'MCP API keys cannot be created in the demo account.'
                : 'Create a key to connect an MCP client to your read-only financial data.'
            }
            action={
              isDemo ? undefined : (
                <Button size="sm" onClick={() => setCreateOpen(true)}>
                  Create key
                </Button>
              )
            }
          />
        ) : (
          <div className="settings-key-list">
            {keys.map(key => (
              <McpKeyRow
                key={key.id}
                apiKey={key}
                onRevoke={setRevokeTarget}
                onDelete={setDeleteTarget}
                revoking={revoking && revokeTarget?.id === key.id}
                deleting={deleting && deleteTarget?.id === key.id}
              />
            ))}
          </div>
        ))}

      <CreateMcpKeyModal
        open={createOpen}
        onClose={closeCreate}
        onCreate={createKey}
        creating={creating}
        error={createError}
        createdKey={createdKey}
      />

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

      <ConfirmDialog
        open={Boolean(deleteTarget)}
        title="Delete revoked key?"
        message={`“${deleteTarget?.label}” will be removed from this list permanently.`}
        confirmLabel="Delete key"
        destructive
        busy={deleting}
        onConfirm={deleteKey}
        onCancel={() => setDeleteTarget(null)}
      />
    </section>
  )
}

function ZerodhaIntegrationSection() {
  const { isDemo } = useAuth()
  const { toast } = useToast()
  const [status, setStatus] = useState(null)
  const [statusState, setStatusState] = useState('loading') // loading | ready | error
  const [modalOpen, setModalOpen] = useState(false)
  const [guideOnly, setGuideOnly] = useState(false)
  const [removeOpen, setRemoveOpen] = useState(false)
  const [removing, setRemoving] = useState(false)

  const loadStatus = useCallback(async () => {
    setStatusState('loading')
    try {
      setStatus(await zerodhaApi.getZerodhaCredentials())
      setStatusState('ready')
    } catch {
      setStatusState('error')
    }
  }, [])

  useEffect(() => {
    loadStatus()
  }, [loadStatus])

  const openCredentials = () => {
    setGuideOnly(false)
    setModalOpen(true)
  }

  const openGuide = () => {
    setGuideOnly(true)
    setModalOpen(true)
  }

  const closeModal = () => {
    setModalOpen(false)
    setGuideOnly(false)
  }

  const handleSaved = nextStatus => {
    setStatus(nextStatus)
    setStatusState('ready')
    closeModal()
    toast('Zerodha credentials saved', 'success')
  }

  const removeCredentials = async () => {
    setRemoving(true)
    try {
      await zerodhaApi.deleteZerodhaCredentials()
      setRemoveOpen(false)
      await loadStatus()
      toast('Zerodha credentials removed', 'success')
    } catch (e) {
      toast(e.response?.data?.error || 'Could not remove Zerodha credentials', 'error')
    } finally {
      setRemoving(false)
    }
  }

  const demoTitle = isDemo ? 'Disabled in demo mode' : undefined
  const configured = Boolean(status?.configured)

  return (
    <section className="card" aria-labelledby="zerodha-credentials-title">
      <div className="settings-section-header">
        <div>
          <div className="card-title" id="zerodha-credentials-title">
            Zerodha connection
          </div>
          <div className="card-sub">Sync holdings with your own free Kite Connect app.</div>
        </div>
        <Button
          onClick={openCredentials}
          disabled={statusState !== 'ready' || isDemo}
          title={demoTitle}
        >
          {configured ? 'Update keys' : 'Configure Zerodha'}
        </Button>
      </div>

      {isDemo ? (
        <div className="demo-notice" role="note">
          Zerodha credentials are disabled in the demo account. Sign in with Google to connect your
          own Kite app.
        </div>
      ) : null}

      {statusState === 'loading' && (
        <div className="settings-loading-stack" aria-hidden="true">
          <Skeleton />
          <Skeleton />
        </div>
      )}

      {statusState === 'error' && (
        <ErrorState
          title="Could not load Zerodha settings"
          message="Your Zerodha credential status is unavailable right now."
          onRetry={loadStatus}
        />
      )}

      {statusState === 'ready' ? (
        <>
          <div className="settings-zerodha__status">
            {configured ? (
              <>
                <Badge variant="positive">Configured</Badge>
                <span className="settings-zerodha__masked">
                  {status?.apiKeyMasked || 'API key saved'}
                </span>
                {status?.updatedAt ? (
                  <span className="settings-zerodha__meta">
                    Updated {formatDay(status.updatedAt)}
                  </span>
                ) : null}
              </>
            ) : (
              <Badge variant="warning">Not configured</Badge>
            )}
          </div>

          {configured ? null : (
            <p className="settings-zerodha__note">
              Zerodha sync needs your own free Kite Personal API Key and Secret — the shared
              app-wide keys are no longer used. <strong>Setup takes about two minutes</strong>, and
              the guide walks you through every step.
            </p>
          )}

          <div className="settings-zerodha__actions">
            <Button variant="secondary" onClick={openGuide} disabled={isDemo} title={demoTitle}>
              Setup guide
            </Button>
            {configured ? (
              <Button
                variant="danger"
                onClick={() => setRemoveOpen(true)}
                disabled={isDemo}
                title={demoTitle}
              >
                Remove keys
              </Button>
            ) : null}
          </div>
        </>
      ) : null}

      <ZerodhaCredentialsModal
        open={modalOpen}
        onClose={closeModal}
        onSaved={handleSaved}
        initialConfigured={configured}
        showGuideByDefault={guideOnly || !configured}
      />

      <ConfirmDialog
        open={removeOpen}
        title="Remove Zerodha credentials?"
        message="Zerodha sync will stop working until you add your Kite API Key and Secret again."
        confirmLabel="Remove keys"
        destructive
        busy={removing}
        onConfirm={removeCredentials}
        onCancel={() => setRemoveOpen(false)}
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
        Import a CAS statement from the Investments page. Zerodha sync uses the API keys you set
        above.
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
