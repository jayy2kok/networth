import Button from '../ui/Button'
import { formatCurrency, formatINR } from '../../utils/formatCurrency'
import { formatDay } from './formatDates'
import './domain.css'

function deltaToneOf(deltaAmount, deltaPercent) {
  const signal = deltaAmount ?? deltaPercent ?? 0
  if (signal > 0) return 'positive'
  if (signal < 0) return 'negative'
  return 'neutral'
}

/**
 * HeroNetWorth — the dashboard's "Wealth Direction" hero (design.md §9.2/§11.3).
 * Shows the net-worth figure, the move versus the previous snapshot, the
 * gross-assets/liabilities split, the snapshot date and the snapshot action.
 */
export default function HeroNetWorth({
  amount,
  deltaAmount,
  deltaPercent,
  grossAssets,
  liabilities,
  asOf,
  onSnapshot,
  snapshotting = false,
  className = '',
  children,
}) {
  const hasDelta = deltaAmount != null || deltaPercent != null
  const tone = deltaToneOf(deltaAmount, deltaPercent)
  const arrow = tone === 'positive' ? '↑' : tone === 'negative' ? '↓' : '→'
  // The arrow carries the direction, so the amount and percent stay unsigned —
  // this matches the KPI delta badges and avoids "↓ -₹15.0K" (review-a #7).
  const deltaParts = []
  if (deltaAmount != null) deltaParts.push(formatINR(Math.abs(deltaAmount)))
  if (deltaPercent != null) deltaParts.push(`${Math.abs(deltaPercent).toFixed(2)}%`)
  const asOfText = formatDay(asOf)

  return (
    <section className={`hero-networth ${className}`.trim()} aria-label="Net worth summary">
      <span className="hero-networth__eyebrow">Net worth</span>
      <div className="hero-networth__amount">{formatCurrency(amount)}</div>

      {hasDelta ? (
        <div className="hero-networth__delta-row">
          <span className={`hero-networth__delta hero-networth__delta--${tone}`}>
            <span aria-hidden="true">{arrow}</span>
            {deltaParts.join(' · ')}
          </span>
          <span>vs previous snapshot</span>
        </div>
      ) : (
        <div className="hero-networth__delta-row">
          <span>No previous snapshot to compare yet</span>
        </div>
      )}

      <div className="hero-networth__split">
        <div className="hero-networth__split-item">
          <span className="hero-networth__split-label">Gross assets</span>
          <span className="hero-networth__split-value">{formatINR(grossAssets)}</span>
        </div>
        <div className="hero-networth__split-item">
          <span className="hero-networth__split-label">Liabilities</span>
          <span className="hero-networth__split-value">{formatINR(liabilities)}</span>
        </div>
      </div>

      <div className="hero-networth__footer">
        <span className="hero-networth__asof">
          {asOfText ? `As of ${asOfText}` : 'Not captured yet'}
        </span>
        {onSnapshot ? (
          <Button type="button" onClick={onSnapshot} loading={snapshotting}>
            Snapshot
          </Button>
        ) : null}
      </div>
      {children}
    </section>
  )
}
