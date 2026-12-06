import Tooltip from '../ui/Tooltip'
import './domain.css'

const DELTA_TONES = new Set(['positive', 'negative', 'neutral', 'warning'])

/**
 * MetricCard — label, primary value, delta badge and a definition tooltip
 * (design.md §9.2). The tooltip trigger is a real button, so keyboard users
 * can reach the definition without hovering.
 */
export default function MetricCard({
  label,
  value,
  deltaText,
  deltaTone = 'neutral',
  hint,
  icon,
  children,
  className = '',
}) {
  const tone = DELTA_TONES.has(deltaTone) ? deltaTone : 'neutral'

  return (
    <div className={`metric-card ${className}`.trim()}>
      <div className="metric-card__head">
        <span className="metric-card__label">
          {label}
          {hint ? <Tooltip text={hint} label={`About ${label}`} /> : null}
        </span>
        {icon ? (
          <span className="metric-card__icon" aria-hidden="true">
            {icon}
          </span>
        ) : null}
      </div>

      <div className="metric-card__value tabular">{value}</div>

      {deltaText ? (
        <span className={`metric-card__delta metric-card__delta--${tone}`}>{deltaText}</span>
      ) : null}

      {children ? <div className="metric-card__body">{children}</div> : null}
    </div>
  )
}
