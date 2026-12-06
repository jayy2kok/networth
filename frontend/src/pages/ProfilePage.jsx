import { useEffect, useState } from 'react'
import { useUser } from '../hooks/useUser'
import { useTheme } from '../hooks/useTheme'
import { useAuth } from '../context/AuthContext'
import { useToast } from '../components/ui/Toast'
import * as userApi from '../services/user'
import { Button, Field, Skeleton, Switch } from '../components'
import './ProfilePage.css'

function formatDate(value) {
  if (!value) return null
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return null
  return date.toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: 'numeric' })
}

export default function ProfilePage() {
  const { user, loading, reload } = useUser()
  const { isDark, toggleTheme } = useTheme()
  const { logout } = useAuth()
  const { toast } = useToast()
  const [form, setForm] = useState({ firstName: '', lastName: '' })
  const [validationError, setValidationError] = useState(null)
  const [saving, setSaving] = useState(false)
  const [avatarFailed, setAvatarFailed] = useState(false)

  useEffect(() => {
    if (user) setForm({ firstName: user.firstName || '', lastName: user.lastName || '' })
  }, [user])

  if (loading) {
    return (
      <div className="profile-page">
        <Skeleton variant="circle" />
        <Skeleton variant="title" />
        <Skeleton variant="card" />
      </div>
    )
  }

  const initials = `${(user?.firstName || 'N')[0]}${(user?.lastName || 'W')[0]}`.toUpperCase()

  const dirty =
    form.firstName !== (user?.firstName || '') || form.lastName !== (user?.lastName || '')

  const save = async () => {
    if (!form.firstName.trim()) {
      setValidationError('First name is required.')
      return
    }
    setValidationError(null)
    setSaving(true)
    try {
      await userApi.updateProfile({
        firstName: form.firstName.trim(),
        lastName: form.lastName.trim(),
      })
      await reload()
      toast('Profile saved', 'success')
    } catch (e) {
      toast(e.response?.data?.error || 'Failed to save profile', 'error')
    } finally {
      setSaving(false)
    }
  }

  const cancel = () => {
    setForm({ firstName: user?.firstName || '', lastName: user?.lastName || '' })
    setValidationError(null)
  }

  return (
    <div className="profile-page">
      <div className="page-header">
        <div>
          <div className="page-title">Profile</div>
          <div className="page-meta">Your identity and preferences</div>
        </div>
      </div>

      {/* Identity */}
      <div className="card profile-identity">
        {user?.avatarUrl && !avatarFailed ? (
          <img
            className="profile-avatar-img"
            src={user.avatarUrl}
            alt=""
            referrerPolicy="no-referrer"
            onError={() => setAvatarFailed(true)}
          />
        ) : (
          <div className="profile-avatar-lg" aria-hidden="true">
            {initials}
          </div>
        )}
        <div className="profile-identity__meta">
          <div className="profile-name">
            {user?.firstName} {user?.lastName}
          </div>
          <div className="profile-email">{user?.email}</div>
          <dl className="profile-metadata">
            {formatDate(user?.createdAt) && (
              <div className="profile-metadata__item">
                <dt>Member since</dt>
                <dd>{formatDate(user.createdAt)}</dd>
              </div>
            )}
            {formatDate(user?.updatedAt) && (
              <div className="profile-metadata__item">
                <dt>Last updated</dt>
                <dd>{formatDate(user.updatedAt)}</dd>
              </div>
            )}
          </dl>
        </div>
      </div>

      {/* Edit form */}
      <div className="card">
        <div className="card-title">Edit profile</div>
        <div className="card-sub">Your name appears in the sidebar and on reports.</div>
        <div className="form-grid">
          <div className="form-field">
            <label htmlFor="first-name" className="form-label">
              First name
            </label>
            <input
              id="first-name"
              className="form-input"
              value={form.firstName}
              aria-invalid={validationError ? 'true' : undefined}
              aria-describedby={validationError ? 'first-name-error' : undefined}
              onChange={e => setForm(f => ({ ...f, firstName: e.target.value }))}
            />
            {validationError && (
              <div className="form-error" id="first-name-error" role="alert">
                {validationError}
              </div>
            )}
          </div>
          <div className="form-field">
            <label htmlFor="last-name" className="form-label">
              Last name
            </label>
            <input
              id="last-name"
              className="form-input"
              value={form.lastName}
              onChange={e => setForm(f => ({ ...f, lastName: e.target.value }))}
            />
          </div>
          <div className="form-field form-field--span2">
            <Field label="Email" htmlFor="email-read-only" help="Signed in with Google">
              <input
                id="email-read-only"
                className="form-input"
                value={user?.email || ''}
                disabled
              />
            </Field>
          </div>
        </div>

        <div className="profile-actions">
          <Button onClick={save} loading={saving} disabled={!dirty}>
            {saving ? 'Saving…' : 'Save changes'}
          </Button>
          <Button variant="ghost" onClick={cancel} disabled={!dirty || saving}>
            Cancel
          </Button>
        </div>
      </div>

      {/* Preferences */}
      <div className="card">
        <div className="card-title">Appearance</div>
        <div className="card-sub">Also available in Settings with a system option.</div>
        <div className="profile-theme-row">
          <Switch
            id="profile-dark-theme"
            checked={isDark}
            onChange={toggleTheme}
            label="Dark theme"
          />
        </div>
      </div>

      {/* Session */}
      <div className="card profile-signout-card">
        <div className="profile-signout">
          <div>
            <div className="card-title">Sign out</div>
            <div className="card-sub">Ends this session on this device.</div>
          </div>
          <Button variant="secondary" onClick={logout}>
            Sign out
          </Button>
        </div>
      </div>
    </div>
  )
}
