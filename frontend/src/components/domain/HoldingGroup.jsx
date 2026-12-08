import { useEffect, useId, useRef, useState } from 'react'
import useIsMobile from '../../hooks/useIsMobile'
import { formatINR, formatPercent } from '../../utils/formatCurrency'
import HoldingRow from './HoldingRow'
import { groupTotals, pnlTone } from './holdingMath'
import './domain.css'

const GROUP_LABELS = {
  EQUITY: 'Equity',
  MUTUAL_FUND: 'Mutual funds',
  ETF: 'ETFs',
  BONDS: 'Bonds & debt',
  DEBT: 'Bonds & debt',
  FIXED_DEPOSITS: 'Fixed deposits',
  CASH_EQUIVALENT: 'Cash equivalent',
  RETIRALS: 'Retirals',
  OTHER: 'Other',
}

function humanizeType(type) {
  if (GROUP_LABELS[type]) return GROUP_LABELS[type]
  return String(type || 'Other')
    .replaceAll('_', ' ')
    .replace(/\b\w/g, character => character.toUpperCase())
}

/**
 * HoldingGroup — collapsible portfolio group with its count, value and P&L
 * (design.md §9.2/§11.4). Renders a desktop table or mobile cards from the
 * same holdings array.
 */
export default function HoldingGroup({
  type,
  holdings = [],
  defaultOpen = false,
  onHistory,
  onEdit,
  onDelete,
  className = '',
}) {
  const isMobile = useIsMobile()
  const [open, setOpen] = useState(defaultOpen)
  // Once the user toggles a group, later defaultOpen recalculations (e.g. the
  // filter changing which groups exist) must not collapse their choice.
  const userToggled = useRef(false)
  const panelId = useId()

  useEffect(() => {
    if (!userToggled.current) setOpen(defaultOpen)
  }, [defaultOpen])

  if (holdings.length === 0) return null

  const totals = groupTotals(holdings)
  const tone = pnlTone(totals.amount)
  const chevronOpen = open ? ' holding-group__chevron--open' : ''

  return (
    <section className={`holding-group ${className}`.trim()}>
      <button
        type="button"
        className="holding-group__header"
        aria-expanded={open}
        aria-controls={panelId}
        onClick={() => {
          userToggled.current = true
          setOpen(current => !current)
        }}
      >
        <span className={`holding-group__chevron${chevronOpen}`} aria-hidden="true">
          <svg width="16" height="16" viewBox="0 0 20 20" fill="none">
            <path
              d="m7.5 5 5 5-5 5"
              stroke="currentColor"
              strokeWidth="1.8"
              strokeLinecap="round"
              strokeLinejoin="round"
            />
          </svg>
        </span>
        <span className="holding-group__label">{humanizeType(type)}</span>
        <span className="holding-group__count">{holdings.length}</span>
        <span className="holding-group__value">{formatINR(totals.current)}</span>
        {totals.percent != null ? (
          <span className={`holding-group__pnl is-${tone}`}>{formatPercent(totals.percent)}</span>
        ) : null}
      </button>

      <div id={panelId} hidden={!open}>
        {open ? (
          isMobile ? (
            <div className="holding-cards">
              {holdings.map(holding => (
                <HoldingRow
                  key={holding.id || holding.name}
                  holding={holding}
                  variant="card"
                  onHistory={onHistory}
                  onEdit={onEdit}
                  onDelete={onDelete}
                />
              ))}
            </div>
          ) : (
            <div className="table-wrap">
              <table className="data-table holding-table">
                <thead>
                  <tr>
                    <th scope="col">Holding</th>
                    <th scope="col" className="holding-row__number">
                      Invested
                    </th>
                    <th scope="col" className="holding-row__number">
                      Current value
                    </th>
                    <th scope="col" className="holding-row__number">
                      Unrealised P&amp;L
                    </th>
                    <th scope="col">Category</th>
                    <th scope="col" className="holding-table__actions">
                      Actions
                    </th>
                  </tr>
                </thead>
                <tbody>
                  {holdings.map(holding => (
                    <HoldingRow
                      key={holding.id || holding.name}
                      holding={holding}
                      variant="desktop"
                      onHistory={onHistory}
                      onEdit={onEdit}
                      onDelete={onDelete}
                    />
                  ))}
                </tbody>
              </table>
            </div>
          )
        ) : null}
      </div>
    </section>
  )
}
