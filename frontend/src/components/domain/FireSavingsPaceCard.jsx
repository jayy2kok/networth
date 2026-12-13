import { useNavigate } from 'react-router-dom'
import { useDashboard } from '../../hooks/useDashboard'
import { formatINR } from '../../utils/formatCurrency'
import { metricHint } from '../../utils/metricLabels'
import Tooltip from '../ui/Tooltip'
import './domain.css'

/**
 * FIRE savings pace — a compact KPI card showing current monthly net savings
 * side-by-side against the monthly savings required to reach the FIRE target
 * by retirement age (design.md §11.3, fire-savings-pace-plan §3.2). It occupies
 * slot 1 of the four-column `.dashboard-kpis` grid, replacing the standalone
 * `Monthly net savings` KPI card and the old full-width panel. Coast state
 * comes straight from the API: `fireRequiredMonthlySavings === 0` means FIRE
 * or Coast FIRE is achieved.
 */
function paceStatus({ current, required, surplus, netWorth, fireAmount }) {
  if (required == null) return { tone: 'neutral', text: 'Setup needed' }
  if (fireAmount > 0 && netWorth >= fireAmount) return { tone: 'positive', text: '✓ FIRE achieved' }
  if (required === 0) return { tone: 'positive', text: '✓ Coast FIRE · ₹0/mo needed' }
  if (current < 0) {
    return { tone: 'negative', text: `↓ Exceeds income by ${formatINR(-current)}/mo` }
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
  if (required === 0) return 'Coast FIRE'
  if (yearsToRetirement != null && yearsToRetirement > 0) {
    return `Retire at ${retirementAge} (${Number(yearsToRetirement).toFixed(1)} yrs)`
  }
  return 'Retire at the configured age'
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

  const barsAria = [
    'FIRE savings pace.',
    `Current net savings ${formatINR(currentMonthlySavings)} per month.`,
    required != null ? `Required for FIRE ${formatINR(required)} per month.` : null,
    `Pace ${onPace ? 'on track' : 'off track'}.`,
  ]
    .filter(Boolean)
    .join(' ')

  return (
    <section className="metric-card fire-pace-kpi" aria-label="FIRE savings pace">
      <header className="metric-card__head">
        <span className="metric-card__label">
          FIRE savings pace
          <Tooltip text={metricHint('fireSavingsPace')} label="About FIRE savings pace" />
        </span>
        <span
          className={`metric-card__delta metric-card__delta--${status.tone} fire-pace-kpi__badge`}
          role="status"
        >
          {status.text}
        </span>
      </header>

      <div className="fire-pace-kpi__pair">
        <div className="fire-pace-kpi__figure">
          <span className="fire-pace-kpi__figure-label">Current / mo</span>
          <span
            className={`fire-pace-kpi__figure-value${
              currentMonthlySavings < 0 ? ' fire-pace-kpi__figure-value--negative' : ''
            }`}
          >
            {formatINR(currentMonthlySavings)}/mo
          </span>
        </div>

        <div className="fire-pace-kpi__figure">
          <span className="fire-pace-kpi__figure-label">Needed / mo</span>
          <span className="fire-pace-kpi__figure-value">
            {required != null ? `${formatINR(required)}/mo` : '—'}
          </span>
        </div>
      </div>

      {required != null ? (
        <div className="metric-card__body">
          <div className="fire-pace-kpi__bars" role="img" aria-label={barsAria}>
            <div className="fire-pace-kpi__bar">
              <span className="fire-pace-kpi__bar-label">Current</span>
              <span className="fire-pace-kpi__bar-track" aria-hidden="true">
                <span
                  className={`fire-pace-kpi__bar-fill fire-pace-kpi__bar-fill--${
                    onPace ? 'positive' : 'negative'
                  }`}
                  style={{ width: `${barWidth(currentMonthlySavings)}%` }}
                />
              </span>
              <span className="fire-pace-kpi__bar-value">
                {formatINR(currentMonthlySavings)}/mo
              </span>
            </div>
            <div className="fire-pace-kpi__bar">
              <span className="fire-pace-kpi__bar-label">Needed</span>
              <span className="fire-pace-kpi__bar-track" aria-hidden="true">
                <span
                  className="fire-pace-kpi__bar-fill fire-pace-kpi__bar-fill--info"
                  style={{ width: `${barWidth(required)}%` }}
                />
              </span>
              <span className="fire-pace-kpi__bar-value">{formatINR(required)}/mo</span>
            </div>
          </div>
          <p className="fire-pace-kpi__meta">
            <strong>Savings rate {savingsRate.toFixed(1)}%</strong>
            {' · '}
            {requiredCaption({ required, fireAmount, netWorth, retirementAge, yearsToRetirement })}
          </p>
        </div>
      ) : (
        <div className="metric-card__body fire-pace-kpi__setup">
          <span className="fire-pace-kpi__setup-text">
            Add a few details to compute your FIRE savings pace:
          </span>
          {setup ? (
            <button
              type="button"
              className="fire-pace-kpi__setup-btn"
              onClick={() => navigate(setup.path)}
            >
              {setup.label}
            </button>
          ) : null}
        </div>
      )}
    </section>
  )
}
