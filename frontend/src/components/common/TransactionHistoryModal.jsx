import { useState, useEffect } from 'react'
import * as profileApi from '../../services/profile'
import Modal from './Modal'
import { FilterChip, FilterChipRow, Badge } from '..'
import { formatINR } from '../../utils/formatCurrency'

// The transaction table is a scrollable region that must accept keyboard focus
// so keyboard users can scroll it; the rule's interactive-element heuristic
// does not account for this legitimate use.
/* eslint-disable jsx-a11y/no-noninteractive-tabindex */

/*
 * Semantic badge variants (design.md §3.3, §9.1) — no raw hex/rgba.
 * Inflow → positive, outflow → negative, neutral events → accent/neutral.
 */
const TYPE_BADGES = {
  PURCHASE: 'positive',
  PURCHASE_SIP: 'positive',
  REDEMPTION: 'negative',
  SWITCH_IN: 'accent',
  SWITCH_OUT: 'warning',
  DIVIDEND_PAYOUT: 'info',
  DIVIDEND_REINVESTMENT: 'info',
  SEGREGATION: 'neutral',
  STAMP_DUTY_TAX: 'neutral',
  TDS_TAX: 'neutral',
  STT_TAX: 'neutral',
  MISC: 'neutral',
  REVERSAL: 'warning',
}

const TYPE_LABELS = {
  ALL: 'All',
  PURCHASE: 'Purchase',
  PURCHASE_SIP: 'SIP',
  REDEMPTION: 'Redemption',
  SWITCH_IN: 'Switch In',
  SWITCH_OUT: 'Switch Out',
  DIVIDEND_PAYOUT: 'Dividend',
  DIVIDEND_REINVESTMENT: 'Div. Reinvest',
}

const FILTER_TYPES = [
  'ALL',
  'PURCHASE',
  'PURCHASE_SIP',
  'REDEMPTION',
  'SWITCH_IN',
  'SWITCH_OUT',
  'DIVIDEND_PAYOUT',
  'DIVIDEND_REINVESTMENT',
]

/**
 * Transaction history drill-down modal for a mutual fund investment.
 * Built on the shared <Modal> (focus trap, Esc, scroll lock) and
 * <FilterChip> with semantic tokens only (review-c D4, visual-a #1).
 * Props:
 *   open       — boolean
 *   investment — InvestmentEntry object (MFInvestment)
 *   onClose    — fn()
 */
export default function TransactionHistoryModal({ open, investment, onClose }) {
  const [txns, setTxns] = useState([])
  const [loading, setLoading] = useState(false)
  const [filter, setFilter] = useState('ALL')
  const [error, setError] = useState(null)

  useEffect(() => {
    if (!open || !investment?.id) return
    setLoading(true)
    setError(null)
    setFilter('ALL')
    profileApi
      .getTransactions(investment.id)
      .then(data => setTxns(data || []))
      .catch(() => setError('Failed to load transactions.'))
      .finally(() => setLoading(false))
  }, [open, investment?.id])

  const filteredTxns = filter === 'ALL' ? txns : txns.filter(t => t.type === filter)

  const totalPurchased = txns
    .filter(t => t.type === 'PURCHASE' || t.type === 'PURCHASE_SIP')
    .reduce((s, t) => s + (t.amount || 0), 0)

  if (!open) return null

  return (
    <Modal
      open={open}
      onClose={onClose}
      title="Transaction History"
      size="wide"
      // Anchor id kept from the legacy implementation for tests/tooling.
      // Modal renders the dialog box; attach the id via a wrapper prop-less hook.
    >
      <div id="txn-history-modal" className="transaction-history-modal">
        {investment && (
          <div className="transaction-history-modal__meta">
            {investment.name}
            {investment.folio && <> · Folio: {investment.folio}</>}
            {investment.units != null && <> · {investment.units.toFixed(3)} units</>}
            {investment.latestNav != null && <> · NAV ₹{investment.latestNav.toFixed(4)}</>}
          </div>
        )}

        <FilterChipRow
          label="Filter transactions by type"
          className="transaction-history-modal__chips"
        >
          {FILTER_TYPES.map(t => (
            <FilterChip key={t} active={filter === t} onClick={() => setFilter(t)}>
              {TYPE_LABELS[t] || t}
            </FilterChip>
          ))}
        </FilterChipRow>

        {loading ? (
          <div className="empty-state" style={{ padding: '3rem 0' }}>
            <div className="empty-desc">Loading transactions…</div>
          </div>
        ) : error ? (
          <div className="form-error">{error}</div>
        ) : filteredTxns.length === 0 ? (
          <div className="empty-state" style={{ padding: '3rem 0' }}>
            <div className="empty-title">No transactions</div>
            <div className="empty-desc">
              {filter !== 'ALL'
                ? `No ${TYPE_LABELS[filter] || filter} transactions found.`
                : 'No transactions found for this investment.'}
            </div>
          </div>
        ) : (
          <div
            className="table-wrap"
            tabIndex={0}
            role="region"
            aria-label="Transactions, scroll for more"
            style={{ maxHeight: '50vh', overflowY: 'auto' }}
          >
            <table className="data-table transaction-history-modal__table">
              <thead>
                <tr>
                  <th>Date</th>
                  <th>Type</th>
                  <th>Description</th>
                  <th style={{ textAlign: 'right' }}>Amount (₹)</th>
                  <th style={{ textAlign: 'right' }}>Units</th>
                  <th style={{ textAlign: 'right' }}>NAV</th>
                  <th style={{ textAlign: 'right' }}>Balance</th>
                </tr>
              </thead>
              <tbody>
                {filteredTxns.map((t, i) => (
                  <tr key={t.id || i}>
                    <td className="transaction-history-modal__date">{t.date}</td>
                    <td>
                      <Badge variant={TYPE_BADGES[t.type] || 'neutral'}>
                        {TYPE_LABELS[t.type] || t.type}
                      </Badge>
                    </td>
                    <td className="transaction-history-modal__description">{t.description}</td>
                    <td style={{ textAlign: 'right', fontVariantNumeric: 'tabular-nums' }}>
                      {t.amount != null ? formatINR(t.amount) : '—'}
                    </td>
                    <td style={{ textAlign: 'right', fontVariantNumeric: 'tabular-nums' }}>
                      {t.units != null ? t.units.toFixed(3) : '—'}
                    </td>
                    <td style={{ textAlign: 'right', fontVariantNumeric: 'tabular-nums' }}>
                      {t.nav != null ? t.nav.toFixed(4) : '—'}
                    </td>
                    <td style={{ textAlign: 'right', fontVariantNumeric: 'tabular-nums' }}>
                      {t.balance != null ? t.balance.toFixed(3) : '—'}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        {/* Footer summary */}
        {!loading && txns.length > 0 && (
          <div className="transaction-history-modal__summary">
            <span>
              <strong>{filteredTxns.length}</strong> of {txns.length} transactions
            </span>
            {totalPurchased > 0 && (
              <span>
                Total purchased: <strong>{formatINR(totalPurchased)}</strong>
              </span>
            )}
          </div>
        )}

        <div className="modal-footer">
          <button type="button" className="btn btn-ghost" onClick={onClose}>
            Close
          </button>
        </div>
      </div>
    </Modal>
  )
}
