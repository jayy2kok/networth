import { useNavigate } from 'react-router-dom'
import { useDashboard } from '../../hooks/useDashboard'
import { formatINR } from '../../utils/formatCurrency'
import { metricHint, metricLabel } from '../../utils/metricLabels'
import Tooltip from '../ui/Tooltip'
import './domain.css'

/**
 * FIRE savings pace — current monthly net savings against the monthly savings
 * required to reach the FIRE target by retirement age (design.md §11.3,
 * fire-savings-pace-plan §3.2). Coastal state comes straight from the API:
 * `fireRequiredMonthlySavings === 0` means FIRE or Coast FIRE is achieved.
 */
function paceStatus({ current, required, surplus, netWorth, fireAmount }) {
  if (required == null) return { tone: 'neutral', text: 'Setup needed' }
  if (fireAmount > 0 && netWorth >= fireAmount) return { tone: 'positive', text: '✓ FIRE achieved' }
  if (required === 0) return { tone: 'positive', text: '✓ Coast FIRE · ₹0/mo needed' }
  if (current < 0) {
    return { tone: 'negative', text: `↓ Spending exceeds income by ${formatINR(-current)}/mo` }
  }
  // A sub-half-rupee surplus is floating-point drift around a full required month;
  // treat it as exactly on pace instead of flashing "Ahead by ₹0/mo" / "Short by ₹0/mo".
  if (required > 0 && current >= 0 && surplus != null && Math.abs(surplus) < 0.5) {
    return { tone: 'positive', text: '✓ On pace · ₹0/mo needed' }
  }
  if (surplus < 0) return { tone: 'negative', text: `↓ Short by ${formatINR(-surplus)}/mo` }
  return { tone: 'positive', text: `↑ Ahead by ${formatINR(surplus)}/mo` }
}

function requiredCaption({ required, fireAmount, netWorth, retirementAge, yearsToRetirement }) {
  if (required == null) return 'Monthly savings needed to reach FIRE cannot be computed yet.'
  if (fireAmount > 0 && netWorth >= fireAmount) return 'FIRE target already reached'
  if (required === 0) return 'Coast FIRE · existing corpus compounds to target'
  if (yearsToRetirement != null && yearsToRetirement > 0) {
    return `By age ${retirementAge} (${Number(yearsToRetirement).toFixed(1)} yrs)`
  }
  return 'By the configured retirement age'
}

/** Actionable path for the missing-input state, or null when computable. */
function setupAction({ required, fireAmount, currentAge, yearsToRetirement }) {
  if (required != null) return null
  if (fireAmount <= 0)
    return { path: '/budget', label: 'Add expenses in Budget to set a FIRE target' }
  if (currentAge == null) return { path: '/settings', label: 'Add your date of birth in Settings' }
  if (yearsToRetirement != null && yearsToRetirement <= 0) {
    return { path: '/settings', label: 'Update your retirement age in Settings' }
  }
  return { path: '/settings', label: 'Update your retirement settings' }
}

export default function FireSavingsPaceCard() {
  const { summary } = useDashboard()
  const navigate = useNavigate()

  if (!summary) return null

  const savingsPA = Number(summary.savingsPA) || 0
  const currentMonthlySavings = savingsPA / 12
  const savingsRate = Number(summary.savingsRate) || 0
  const fireAmount = Number(summary.fireAmount) || 0
  const netWorth = Number(summary.netWorth) || 0
  const { retirementAge, currentAge, yearsToRetirement } = summary
  const required = summary.fireRequiredMonthlySavings ?? null
  const surplus = summary.fireMonthlySavingsSurplus ?? null
  // Sub-half-rupee surplus is floating-point drift around a full required month.
  const nearZeroSurplus = surplus != null && Math.abs(surplus) < 0.5

  const status = paceStatus({
    current: currentMonthlySavings,
    required,
    surplus,
    netWorth,
    fireAmount,
  })
  const setup = setupAction({ required, fireAmount, currentAge, yearsToRetirement })

  // Dual comparison bars scale to the larger of the two (never dividing by zero).
  const onPace =
    required != null &&
    (currentMonthlySavings >= required ||
      (required > 0 && currentMonthlySavings >= 0 && nearZeroSurplus))
  const barScale = Math.max(Math.max(0, currentMonthlySavings), required ?? 0)
  // Clamp the fill width at zero so a negative savings month never renders a negative width.
  const barWidth = value => (barScale > 0 ? (Math.max(0, value) / barScale) * 100 : 0)

  const surplusTone =
    surplus == null
      ? ''
      : surplus >= 0 || nearZeroSurplus
        ? ' fire-pace__stat-value--positive'
        : ' fire-pace__stat-value--negative'

  const barsAria = [
    'FIRE savings pace.',
    `Current net savings ${formatINR(currentMonthlySavings)} per month.`,
    required != null ? `Required for FIRE ${formatINR(required)} per month.` : null,
    `Pace ${onPace ? 'on track' : 'off track'}.`,
  ]
    .filter(Boolean)
    .join(' ')

  return (
    <section className="dashboard-panel fire-pace" aria-label="FIRE savings pace">
      <header className="fire-pace__head">
        <h2 className="fire-pace__title">
          FIRE savings pace
          <Tooltip text={metricHint('fireSavingsPace')} label="About FIRE savings pace" />
        </h2>
        <span className={`fire-pace__badge fire-pace__badge--${status.tone}`} role="status">
          {status.text}
        </span>
      </header>

      <div className="fire-pace__stats">
        <div className="fire-pace__stat">
          <span className="fire-pace__stat-label">Current net savings</span>
          <span
            className={`fire-pace__stat-value${
              currentMonthlySavings < 0 ? ' fire-pace__stat-value--negative' : ''
            }`}
          >
            {formatINR(currentMonthlySavings)}/mo
          </span>
          <span className="fire-pace__stat-caption">
            {formatINR(savingsPA)}/yr · {savingsRate.toFixed(1)}% rate
          </span>
        </div>

        <div className="fire-pace__stat">
          <span className="fire-pace__stat-label">{metricLabel('fireRequiredMonthlySavings')}</span>
          <span className="fire-pace__stat-value">
            {required != null ? `${formatINR(required)}/mo` : '—'}
          </span>
          <span className="fire-pace__stat-caption">
            {requiredCaption({ required, fireAmount, netWorth, retirementAge, yearsToRetirement })}
          </span>
        </div>

        <div className="fire-pace__stat">
          <span className="fire-pace__stat-label">Monthly pace difference</span>
          <span className={`fire-pace__stat-value${surplusTone}`}>
            {surplus != null
              ? nearZeroSurplus
                ? `${formatINR(0)}/mo`
                : `${surplus >= 0 ? '+' : '-'}${formatINR(Math.abs(surplus))}/mo`
              : '—'}
          </span>
          <span className="fire-pace__stat-caption">
            {surplus == null
              ? '—'
              : nearZeroSurplus
                ? 'On required pace'
                : surplus >= 0
                  ? 'Buffer above required pace'
                  : 'Additional monthly savings needed'}
          </span>
        </div>
      </div>

      {required != null ? (
        <div className="fire-pace__bars" role="img" aria-label={barsAria}>
          <div className="fire-pace__bar">
            <span className="fire-pace__bar-label">Current net savings</span>
            <span className="fire-pace__bar-track" aria-hidden="true">
              <span
                className={`fire-pace__bar-fill fire-pace__bar-fill--${
                  onPace ? 'positive' : 'negative'
                }`}
                style={{ width: `${barWidth(currentMonthlySavings)}%` }}
              />
            </span>
            <span className="fire-pace__bar-value">{formatINR(currentMonthlySavings)}/mo</span>
          </div>
          <div className="fire-pace__bar">
            <span className="fire-pace__bar-label">Required for FIRE</span>
            <span className="fire-pace__bar-track" aria-hidden="true">
              <span
                className="fire-pace__bar-fill fire-pace__bar-fill--info"
                style={{ width: `${barWidth(required)}%` }}
              />
            </span>
            <span className="fire-pace__bar-value">{formatINR(required)}/mo</span>
          </div>
        </div>
      ) : null}

      {setup ? (
        <div className="fire-pace__setup">
          <span className="fire-pace__setup-text">To compute your FIRE savings pace:</span>
          <button
            type="button"
            className="fire-pace__setup-btn"
            onClick={() => navigate(setup.path)}
          >
            {setup.label}
          </button>
        </div>
      ) : null}
    </section>
  )
}
