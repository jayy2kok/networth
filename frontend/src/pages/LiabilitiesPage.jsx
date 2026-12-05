import { useState } from 'react'
import { useProfile } from '../hooks/useProfile'
import Modal from '../components/common/Modal'
import * as profileApi from '../services/profile'
import { formatINR } from '../utils/formatCurrency'
import useIsMobile from '../hooks/useIsMobile'
import MobileAccordionRow from '../components/common/MobileAccordionRow'
import GroupName from '../components/common/GroupName'

const TYPES = ['HOME_LOAN', 'PERSONAL_LOAN', 'CAR_LOAN', 'EDUCATION_LOAN', 'OTHER']
const LOAN_TYPES = ['REGULAR', 'OD']
const BLANK = {
  name: '',
  type: 'HOME_LOAN',
  outstandingAmount: '',
  emi: '',
  roi: '',
  loanType: 'REGULAR',
  currency: 'INR',
  firstEmiDate: '',
  tenureYears: '',
  remainingEmis: '',
}

function typeBadge(t) {
  const m = {
    HOME_LOAN: 'home-loan',
    PERSONAL_LOAN: 'need',
    CAR_LOAN: 'want',
    EDUCATION_LOAN: 'equity',
    OTHER: 'default',
  }
  return `badge badge--${m[t] || 'default'}`
}

export default function LiabilitiesPage() {
  const isMobile = useIsMobile()
  const { profile, loading, reload } = useProfile()
  const [modal, setModal] = useState({ open: false, item: null })
  const [form, setForm] = useState(BLANK)
  const [saving, setSaving] = useState(false)
  const [err, setErr] = useState(null)
  const [expandedTypes, setExpandedTypes] = useState({})

  const list = profile?.liabilities || []
  const totalOut = list.reduce((s, l) => s + (l.outstandingAmount || 0), 0)
  const totalEmi = list.reduce((s, l) => s + (l.emi || 0), 0)
  const allocation = value => `${(totalOut ? (value / totalOut) * 100 : 0).toFixed(2)}%`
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
      type: item.type || 'HOME_LOAN',
      outstandingAmount: item.outstandingAmount ?? '',
      emi: item.emi ?? '',
      roi: item.roi ?? '',
      loanType: item.loanType || 'REGULAR',
      currency: item.currency || 'INR',
      firstEmiDate: item.firstEmiDate || '',
      tenureYears: item.tenureYears ?? '',
      remainingEmis: item.remainingEmis ?? '',
    })
    setErr(null)
    setModal({ open: true, item })
  }
  const close = () => setModal({ open: false, item: null })

  const save = async () => {
    if (!form.name.trim() || !form.outstandingAmount) {
      setErr('Name and outstanding amount are required')
      return
    }
    setSaving(true)
    setErr(null)
    try {
      const payload = {
        ...form,
        outstandingAmount: +form.outstandingAmount,
        emi: form.emi ? +form.emi : null,
        roi: form.roi ? +form.roi : null,
        tenureYears: form.tenureYears ? +form.tenureYears : null,
        remainingEmis: form.remainingEmis ? +form.remainingEmis : null,
        firstEmiDate: form.firstEmiDate || null,
      }
      if (modal.item) await profileApi.updateLiability(modal.item.id, payload)
      else await profileApi.addLiability(payload)
      await reload()
      close()
    } catch (e) {
      setErr(e.response?.data?.error || 'Save failed')
    } finally {
      setSaving(false)
    }
  }

  const del = async id => {
    if (!window.confirm('Delete this loan?')) return
    try {
      await profileApi.deleteLiability(id)
      await reload()
    } catch {
      alert('Delete failed')
    }
  }

  const f = v => form[v]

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
          <div className="stat-pill-label">Total Outstanding</div>
          <div className="stat-pill-value text-loss">{formatINR(totalOut)}</div>
        </div>
        <div className="stat-pill">
          <div className="stat-pill-label">Monthly EMI</div>
          <div className="stat-pill-value text-loss">{formatINR(totalEmi)}</div>
        </div>
        <div className="stat-pill">
          <div className="stat-pill-label">Annual EMI Outflow</div>
          <div className="stat-pill-value text-loss">{formatINR(totalEmi * 12)}</div>
        </div>
        <div className="stat-pill">
          <div className="stat-pill-label">Active Loans</div>
          <div className="stat-pill-value">{list.length}</div>
        </div>
      </div>

      <div className="page-header">
        <div>
          <div className="page-title">Liabilities</div>
          <div className="page-meta">
            {list.length} {list.length === 1 ? 'loan' : 'loans'}
          </div>
        </div>
        <button type="button" className="btn btn-primary" onClick={openAdd}>
          + Add Loan
        </button>
      </div>

      {list.length === 0 ? (
        <div className="card">
          <div className="empty-state">
            <div className="empty-icon">💳</div>
            <div className="empty-title">No liabilities</div>
            <div className="empty-desc">
              Add home loans, car loans, personal loans and other debts.
            </div>
          </div>
        </div>
      ) : (
        groups.map(([type, items]) => {
          const outstanding = items.reduce((sum, item) => sum + (item.outstandingAmount ?? 0), 0)
          const emi = items.reduce((sum, item) => sum + (item.emi ?? 0), 0)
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
                  <small>Outstanding</small>
                  <strong>{formatINR(outstanding)}</strong>
                </span>
                <span className="investment-group-stat">
                  <small>Monthly EMI</small>
                  <strong>{formatINR(emi)}</strong>
                </span>
                <span className="investment-group-stat">
                  <small>Allocation</small>
                  <strong>{allocation(outstanding)}</strong>
                </span>
              </button>
              {expanded &&
                (isMobile ? (
                  <div>
                    <div className="accordion-list">
                      {items.map(l => (
                        <MobileAccordionRow
                          key={l.id}
                          summaryLeft={
                            <div
                              style={{
                                display: 'flex',
                                flexDirection: 'column',
                                gap: '0.25rem',
                                alignItems: 'flex-start',
                              }}
                            >
                              <span style={{ fontWeight: 600 }}>{l.name}</span>
                              <span
                                className={typeBadge(l.type)}
                                style={{ alignSelf: 'flex-start' }}
                              >
                                {l.type?.replace(/_/g, ' ')}
                              </span>
                            </div>
                          }
                          summaryRight={
                            <span className="text-loss">
                              {formatINR(l.outstandingAmount)} ·{' '}
                              {allocation(l.outstandingAmount ?? 0)}
                            </span>
                          }
                          actions={
                            <>
                              <button
                                type="button"
                                className="btn btn-ghost btn-sm"
                                onClick={() => openEdit(l)}
                              >
                                Edit
                              </button>
                              <button
                                type="button"
                                className="btn btn-danger btn-sm"
                                onClick={() => del(l.id)}
                              >
                                Del
                              </button>
                            </>
                          }
                        >
                          <span className="accordion-detail-label">Outstanding</span>
                          <span className="text-loss">{formatINR(l.outstandingAmount)}</span>

                          <span className="accordion-detail-label">EMI / Month</span>
                          <span>{l.emi ? formatINR(l.emi) : '—'}</span>

                          <span className="accordion-detail-label">Interest Rate</span>
                          <span>{l.roi != null ? `${l.roi}%` : '—'}</span>

                          <span className="accordion-detail-label">Loan Type</span>
                          <span className="badge badge--default" style={{ alignSelf: 'start' }}>
                            {l.loanType}
                          </span>

                          <span className="accordion-detail-label">Remaining EMIs</span>
                          <span>{l.remainingEmis ?? '—'}</span>
                        </MobileAccordionRow>
                      ))}
                    </div>
                    <div
                      className="table-footer"
                      style={{
                        borderRadius: 'var(--radius-card)',
                        border: '1px solid var(--color-border)',
                        marginTop: '0.5rem',
                      }}
                    >
                      <span>
                        Total outstanding:{' '}
                        <span className="table-total text-loss">{formatINR(outstanding)}</span>
                      </span>
                      <span>
                        Monthly EMI: <span className="table-total text-loss">{formatINR(emi)}</span>
                      </span>
                    </div>
                  </div>
                ) : (
                  <div className="table-wrap">
                    <table className="data-table">
                      <thead>
                        <tr>
                          <th>Name</th>
                          <th>Type</th>
                          <th>Outstanding</th>
                          <th>EMI/mo</th>
                          <th>Allocation</th>
                          <th>ROI %</th>
                          <th>Loan Type</th>
                          <th>Rem. EMIs</th>
                          <th aria-label="Actions" />
                        </tr>
                      </thead>
                      <tbody>
                        {items.map(l => (
                          <tr key={l.id}>
                            <td style={{ fontWeight: 600 }}>{l.name}</td>
                            <td>
                              <span className={typeBadge(l.type)}>
                                {l.type?.replace(/_/g, ' ')}
                              </span>
                            </td>
                            <td className="text-loss">{formatINR(l.outstandingAmount)}</td>
                            <td>{l.emi ? formatINR(l.emi) : '—'}</td>
                            <td>{allocation(l.outstandingAmount ?? 0)}</td>
                            <td>{l.roi != null ? `${l.roi}%` : '—'}</td>
                            <td>
                              <span className="badge badge--default">{l.loanType}</span>
                            </td>
                            <td>{l.remainingEmis ?? '—'}</td>
                            <td>
                              <div className="actions-cell">
                                <button
                                  type="button"
                                  className="btn btn-ghost btn-sm"
                                  onClick={() => openEdit(l)}
                                >
                                  Edit
                                </button>
                                <button
                                  type="button"
                                  className="btn btn-danger btn-sm"
                                  onClick={() => del(l.id)}
                                >
                                  Del
                                </button>
                              </div>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                    <div className="table-footer">
                      <span>
                        Total outstanding:{' '}
                        <span className="table-total text-loss">{formatINR(outstanding)}</span>
                      </span>
                      <span>
                        Monthly EMI: <span className="table-total text-loss">{formatINR(emi)}</span>
                      </span>
                    </div>
                  </div>
                ))}
            </section>
          )
        })
      )}

      <Modal open={modal.open} title={modal.item ? 'Edit Loan' : 'Add Loan'} onClose={close}>
        <div className="form-grid">
          <div className="form-field form-field--span2">
            <label htmlFor="loan-name" className="form-label">
              Loan Name *
            </label>
            <input
              id="loan-name"
              className="form-input"
              placeholder="e.g. Bank of India HL"
              value={f('name')}
              onChange={e => setForm(p => ({ ...p, name: e.target.value }))}
            />
          </div>
          <div className="form-field">
            <label htmlFor="type" className="form-label">
              Type
            </label>
            <select
              id="type"
              className="form-select"
              value={f('type')}
              onChange={e => setForm(p => ({ ...p, type: e.target.value }))}
            >
              {TYPES.map(t => (
                <option key={t} value={t}>
                  {t.replace(/_/g, ' ')}
                </option>
              ))}
            </select>
          </div>
          <div className="form-field">
            <label htmlFor="loan-sub-type" className="form-label">
              Loan Sub-type
            </label>
            <select
              id="loan-sub-type"
              className="form-select"
              value={f('loanType')}
              onChange={e => setForm(p => ({ ...p, loanType: e.target.value }))}
            >
              {LOAN_TYPES.map(t => (
                <option key={t} value={t}>
                  {t}
                </option>
              ))}
            </select>
          </div>
          <div className="form-field">
            <label htmlFor="outstanding-amount" className="form-label">
              Outstanding Amount *
            </label>
            <input
              id="outstanding-amount"
              className="form-input"
              type="number"
              min="0"
              placeholder="0"
              value={f('outstandingAmount')}
              onChange={e => setForm(p => ({ ...p, outstandingAmount: e.target.value }))}
            />
          </div>
          <div className="form-field">
            <label htmlFor="emi-month" className="form-label">
              EMI / Month
            </label>
            <input
              id="emi-month"
              className="form-input"
              type="number"
              min="0"
              placeholder="0"
              value={f('emi')}
              onChange={e => setForm(p => ({ ...p, emi: e.target.value }))}
            />
          </div>
          <div className="form-field">
            <label htmlFor="interest-rate" className="form-label">
              Interest Rate (%)
            </label>
            <input
              id="interest-rate"
              className="form-input"
              type="number"
              step="0.01"
              placeholder="7.25"
              value={f('roi')}
              onChange={e => setForm(p => ({ ...p, roi: e.target.value }))}
            />
          </div>
          <div className="form-field">
            <label htmlFor="currency" className="form-label">
              Currency
            </label>
            <input
              id="currency"
              className="form-input"
              placeholder="INR"
              value={f('currency')}
              maxLength={3}
              onChange={e => setForm(p => ({ ...p, currency: e.target.value.toUpperCase() }))}
            />
          </div>
          <div className="form-field">
            <label htmlFor="first-emi-date" className="form-label">
              First EMI Date
            </label>
            <input
              id="first-emi-date"
              className="form-input"
              type="date"
              value={f('firstEmiDate')}
              onChange={e => setForm(p => ({ ...p, firstEmiDate: e.target.value }))}
            />
          </div>
          <div className="form-field">
            <label htmlFor="tenure-years" className="form-label">
              Tenure (years)
            </label>
            <input
              id="tenure-years"
              className="form-input"
              type="number"
              min="0"
              placeholder="20"
              value={f('tenureYears')}
              onChange={e => setForm(p => ({ ...p, tenureYears: e.target.value }))}
            />
          </div>
          <div className="form-field">
            <label htmlFor="remaining-emis" className="form-label">
              Remaining EMIs
            </label>
            <input
              id="remaining-emis"
              className="form-input"
              type="number"
              min="0"
              placeholder="233"
              value={f('remainingEmis')}
              onChange={e => setForm(p => ({ ...p, remainingEmis: e.target.value }))}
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
