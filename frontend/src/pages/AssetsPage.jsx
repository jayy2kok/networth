import { useState } from 'react'
import { useProfile } from '../hooks/useProfile'
import Modal from '../components/common/Modal'
import * as profileApi from '../services/profile'
import { formatINR, formatPercent } from '../utils/formatCurrency'
import useIsMobile from '../hooks/useIsMobile'
import MobileAccordionRow from '../components/common/MobileAccordionRow'
import GroupName from '../components/common/GroupName'

const TYPES = ['REAL_ESTATE', 'VEHICLE', 'JEWELRY', 'GOLD', 'OTHER']
const BLANK = {
  name: '',
  type: 'REAL_ESTATE',
  acquisitionCost: '',
  currentValue: '',
  currency: 'INR',
}

function typeBadge(t) {
  const m = {
    REAL_ESTATE: 'real-estate',
    VEHICLE: 'default',
    JEWELRY: 'want',
    GOLD: 'equity',
    OTHER: 'default',
  }
  return `badge badge--${m[t] || 'default'}`
}

export default function AssetsPage() {
  const isMobile = useIsMobile()
  const { profile, loading, reload } = useProfile()
  const [modal, setModal] = useState({ open: false, item: null })
  const [form, setForm] = useState(BLANK)
  const [saving, setSaving] = useState(false)
  const [err, setErr] = useState(null)
  const [expandedTypes, setExpandedTypes] = useState({})

  const list = profile?.assets || []
  const totalAcq = list.reduce((s, a) => s + (a.acquisitionCost || 0), 0)
  const totalCurr = list.reduce((s, a) => s + (a.currentValueINR ?? a.currentValue ?? 0), 0)
  const totalGain = totalCurr - totalAcq
  const allocation = value => `${(totalCurr ? (value / totalCurr) * 100 : 0).toFixed(2)}%`
  const groups = Object.entries(
    list.reduce((result, item) => {
      const type = item.type || 'OTHER'
      return { ...result, [type]: [...(result[type] || []), item] }
    }, {}),
  )

  const openAdd = () => {
    setForm(BLANK)
    setErr(null)
    setModal({ open: true, item: null })
  }
  const openEdit = item => {
    setForm({
      name: item.name || '',
      type: item.type || 'REAL_ESTATE',
      acquisitionCost: item.acquisitionCost ?? '',
      currentValue: item.currentValue ?? '',
      currency: item.currency || 'INR',
    })
    setErr(null)
    setModal({ open: true, item })
  }
  const close = () => setModal({ open: false, item: null })

  const save = async () => {
    if (!form.name.trim() || !form.currentValue) {
      setErr('Name and current value are required')
      return
    }
    setSaving(true)
    setErr(null)
    try {
      const payload = {
        ...form,
        acquisitionCost: +form.acquisitionCost || 0,
        currentValue: +form.currentValue,
      }
      if (modal.item) {
        await profileApi.updateAsset(modal.item.id, payload)
      } else {
        await profileApi.addAsset(payload)
      }
      await reload()
      close()
    } catch (e) {
      setErr(e.response?.data?.error || 'Save failed')
    } finally {
      setSaving(false)
    }
  }

  const del = async id => {
    if (!window.confirm('Delete this asset?')) return
    try {
      await profileApi.deleteAsset(id)
      await reload()
    } catch {
      alert('Delete failed')
    }
  }

  if (loading)
    return (
      <div className="empty-state">
        <div className="empty-desc">Loading…</div>
      </div>
    )

  return (
    <>
      <div className="stat-row">
        <div className="stat-pill">
          <div className="stat-pill-label">Acquisition Cost</div>
          <div className="stat-pill-value">{formatINR(totalAcq)}</div>
        </div>
        <div className="stat-pill">
          <div className="stat-pill-label">Current Value (INR)</div>
          <div className="stat-pill-value">{formatINR(totalCurr)}</div>
        </div>
        <div className="stat-pill">
          <div className="stat-pill-label">Appreciation</div>
          <div className={`stat-pill-value ${totalGain >= 0 ? 'text-gain' : 'text-loss'}`}>
            {formatINR(totalGain)}
          </div>
        </div>
        <div className="stat-pill">
          <div className="stat-pill-label">Assets</div>
          <div className="stat-pill-value">{list.length}</div>
        </div>
      </div>

      <div className="page-header">
        <div>
          <div className="page-title">Assets</div>
          <div className="page-meta">
            {list.length} {list.length === 1 ? 'entry' : 'entries'}
          </div>
        </div>
        <button type="button" className="btn btn-primary" onClick={openAdd}>
          + Add Asset
        </button>
      </div>

      {list.length === 0 ? (
        <div className="card">
          <div className="empty-state">
            <div className="empty-icon">🏠</div>
            <div className="empty-title">No assets yet</div>
            <div className="empty-desc">
              Add real estate, vehicles, jewellery, gold, and other physical assets.
            </div>
          </div>
        </div>
      ) : (
        groups.map(([type, items]) => {
          const current = items.reduce(
            (sum, a) => sum + (a.currentValueINR ?? a.currentValue ?? 0),
            0,
          )
          const acquired = items.reduce((sum, a) => sum + (a.acquisitionCost ?? 0), 0)
          const expanded = !!expandedTypes[type]
          return (
            <section className="investment-group" key={type}>
              <button
                type="button"
                className="investment-group-header"
                aria-expanded={expanded}
                onClick={() =>
                  setExpandedTypes(previous => ({ ...previous, [type]: !previous[type] }))
                }
              >
                <GroupName type={type} count={items.length} />
                <span className="investment-group-stat">
                  <small>Acquisition Cost</small>
                  <strong>{formatINR(acquired)}</strong>
                </span>
                <span className="investment-group-stat">
                  <small>Current Value</small>
                  <strong>{formatINR(current)}</strong>
                </span>
                <span className="investment-group-stat">
                  <small>Appreciation</small>
                  <strong>{formatINR(current - acquired)}</strong>
                </span>
                <span className="investment-group-stat">
                  <small>Allocation</small>
                  <strong>{allocation(current)}</strong>
                </span>
              </button>
              {expanded &&
                (isMobile ? (
                  <div>
                    <div className="accordion-list">
                      {items.map(a => {
                        const pct = a.percentChange || 0
                        return (
                          <MobileAccordionRow
                            key={a.id}
                            summaryLeft={
                              <div
                                style={{
                                  display: 'flex',
                                  flexDirection: 'column',
                                  gap: '0.25rem',
                                  alignItems: 'flex-start',
                                }}
                              >
                                <span style={{ fontWeight: 600 }}>{a.name}</span>
                                <span
                                  className={typeBadge(a.type)}
                                  style={{ alignSelf: 'flex-start' }}
                                >
                                  {a.type?.replace('_', ' ')}
                                </span>
                              </div>
                            }
                            summaryRight={
                              <span>
                                {formatINR(a.currentValueINR ?? a.currentValue)} ·{' '}
                                {allocation(a.currentValueINR ?? a.currentValue ?? 0)}
                              </span>
                            }
                            actions={
                              <>
                                <button
                                  type="button"
                                  className="btn btn-ghost btn-sm"
                                  onClick={() => openEdit(a)}
                                >
                                  Edit
                                </button>
                                <button
                                  type="button"
                                  className="btn btn-danger btn-sm"
                                  onClick={() => del(a.id)}
                                >
                                  Del
                                </button>
                              </>
                            }
                          >
                            <span className="accordion-detail-label">Acquisition Cost</span>
                            <span>{formatINR(a.acquisitionCost)}</span>

                            <span className="accordion-detail-label">Current Value</span>
                            <span>{formatINR(a.currentValueINR ?? a.currentValue)}</span>

                            <span className="accordion-detail-label">Currency</span>
                            <span>{a.currency}</span>

                            <span className="accordion-detail-label">Change %</span>
                            <span className={pct >= 0 ? 'text-gain' : 'text-loss'}>
                              {formatPercent(pct)}
                            </span>
                          </MobileAccordionRow>
                        )
                      })}
                    </div>
                    <div
                      className="table-footer"
                      style={{
                        borderRadius: 'var(--radius-card)',
                        border: '1px solid var(--color-border)',
                        marginTop: '0.5rem',
                      }}
                    >
                      <span>Assets: {items.length}</span>
                      <span className="table-total">Current Value: {formatINR(current)}</span>
                    </div>
                  </div>
                ) : (
                  <div className="table-wrap">
                    <table className="data-table">
                      <thead>
                        <tr>
                          <th>Name</th>
                          <th>Type</th>
                          <th>Acquisition Cost</th>
                          <th>Current Value (INR)</th>
                          <th>Allocation</th>
                          <th>Currency</th>
                          <th>Change %</th>
                          <th aria-label="Actions" />
                        </tr>
                      </thead>
                      <tbody>
                        {items.map(a => {
                          const pct = a.percentChange || 0
                          return (
                            <tr key={a.id}>
                              <td style={{ fontWeight: 600 }}>{a.name}</td>
                              <td>
                                <span className={typeBadge(a.type)}>
                                  {a.type?.replace('_', ' ')}
                                </span>
                              </td>
                              <td>{formatINR(a.acquisitionCost)}</td>
                              <td>{formatINR(a.currentValueINR ?? a.currentValue)}</td>
                              <td>{allocation(a.currentValueINR ?? a.currentValue ?? 0)}</td>
                              <td style={{ color: 'var(--color-text-secondary)' }}>{a.currency}</td>
                              <td className={pct >= 0 ? 'text-gain' : 'text-loss'}>
                                {formatPercent(pct)}
                              </td>
                              <td>
                                <div className="actions-cell">
                                  <button
                                    type="button"
                                    className="btn btn-ghost btn-sm"
                                    onClick={() => openEdit(a)}
                                  >
                                    Edit
                                  </button>
                                  <button
                                    type="button"
                                    className="btn btn-danger btn-sm"
                                    onClick={() => del(a.id)}
                                  >
                                    Del
                                  </button>
                                </div>
                              </td>
                            </tr>
                          )
                        })}
                      </tbody>
                    </table>
                    <div className="table-footer">
                      <span>Assets: {items.length}</span>
                      <span className="table-total">Current Value: {formatINR(current)}</span>
                    </div>
                  </div>
                ))}
            </section>
          )
        })
      )}

      <Modal open={modal.open} title={modal.item ? 'Edit Asset' : 'Add Asset'} onClose={close}>
        <div className="form-grid">
          <div className="form-field form-field--span2">
            <label htmlFor="name" className="form-label">
              Name *
            </label>
            <input
              id="name"
              className="form-input"
              placeholder="e.g. Ganga Kalash Flat"
              value={form.name}
              onChange={e => setForm(f => ({ ...f, name: e.target.value }))}
            />
          </div>
          <div className="form-field">
            <label htmlFor="type" className="form-label">
              Type *
            </label>
            <select
              id="type"
              className="form-select"
              value={form.type}
              onChange={e => setForm(f => ({ ...f, type: e.target.value }))}
            >
              {TYPES.map(t => (
                <option key={t} value={t}>
                  {t.replace('_', ' ')}
                </option>
              ))}
            </select>
          </div>
          <div className="form-field">
            <label htmlFor="currency" className="form-label">
              Currency
            </label>
            <input
              id="currency"
              className="form-input"
              placeholder="INR"
              value={form.currency}
              maxLength={3}
              onChange={e => setForm(f => ({ ...f, currency: e.target.value.toUpperCase() }))}
            />
          </div>
          <div className="form-field">
            <label htmlFor="acquisition-cost" className="form-label">
              Acquisition Cost
            </label>
            <input
              id="acquisition-cost"
              className="form-input"
              type="number"
              min="0"
              placeholder="0"
              value={form.acquisitionCost}
              onChange={e => setForm(f => ({ ...f, acquisitionCost: e.target.value }))}
            />
          </div>
          <div className="form-field">
            <label htmlFor="current-value-in" className="form-label">
              Current Value * (in {form.currency || 'INR'})
            </label>
            <input
              id="current-value-in"
              className="form-input"
              type="number"
              min="0"
              placeholder="0"
              value={form.currentValue}
              onChange={e => setForm(f => ({ ...f, currentValue: e.target.value }))}
            />
          </div>
        </div>
        {err && <div className="form-error">{err}</div>}
        <div className="modal-footer">
          <button type="button" className="btn btn-ghost" onClick={close}>
            Cancel
          </button>
          <button type="button" className="btn btn-primary" onClick={save} disabled={saving}>
            {saving ? 'Saving…' : modal.item ? 'Update' : 'Add'}
          </button>
        </div>
      </Modal>
    </>
  )
}
