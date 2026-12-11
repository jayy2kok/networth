import { EditIconButton } from '../ui/ActionIcons'
import { formatINR } from '../../utils/formatCurrency'
import './domain.css'

const VIEW_WIDTH = 220
const VIEW_HEIGHT = 170
const CENTRE_X = 110
const CENTRE_Y = 110
const RADIUS = 86
const START_ANGLE = 150
const SWEEP = 240

function polarPoint(angle) {
  const radians = (angle * Math.PI) / 180
  return {
    x: CENTRE_X + RADIUS * Math.cos(radians),
    y: CENTRE_Y + RADIUS * Math.sin(radians),
  }
}

function arcPath(sweep) {
  const start = polarPoint(START_ANGLE)
  const end = polarPoint(START_ANGLE + sweep)
  const largeArc = sweep > 180 ? 1 : 0
  return `M ${start.x.toFixed(2)} ${start.y.toFixed(2)} A ${RADIUS} ${RADIUS} 0 ${largeArc} 1 ${end.x.toFixed(2)} ${end.y.toFixed(2)}`
}

function formatYears(value) {
  return value == null || Number.isNaN(Number(value)) ? '—' : `${Number(value).toFixed(1)} yrs`
}

function clampPercent(value) {
  const numeric = Number(value)
  if (Number.isNaN(numeric)) return 0
  return Math.min(100, Math.max(0, numeric))
}

/**
 * FireGauge — 240° progress arc with a text alternative (design.md §9.2/§12).
 * When the projection inputs are missing the arc stays dashed and empty rather
 * than inventing a years-to-FIRE figure.
 */
export default function FireGauge({
  achievedPct = 0,
  target,
  stillNeed,
  yearsToFire,
  runwayYears,
  currentAge,
  retirementAge,
  onEditRetirement,
  className = '',
}) {
  const percent = clampPercent(achievedPct)
  const hasProjection = yearsToFire != null && currentAge != null
  const missingNote =
    currentAge == null
      ? 'Add your date of birth in Settings to project FIRE.'
      : 'Add expenses in Budget to project years to FIRE.'

  const legend = [
    { label: 'FIRE target', value: formatINR(target) },
    { label: 'Still need', value: formatINR(stillNeed) },
    { label: 'Years to FIRE', value: hasProjection ? formatYears(yearsToFire) : '—' },
    { label: 'Cash runway', value: formatYears(runwayYears) },
  ]

  const ariaLabel = [
    `FIRE progress ${percent.toFixed(1)}%.`,
    `Target ${formatINR(target)}.`,
    `Still need ${formatINR(stillNeed)}.`,
    hasProjection ? `Years to FIRE ${formatYears(yearsToFire)}.` : 'Years to FIRE unavailable.',
    `Cash runway ${formatYears(runwayYears)}.`,
  ].join(' ')

  return (
    <div className={`fire-gauge ${className}`.trim()}>
      <figure className="fire-gauge__figure">
        <svg
          className="fire-gauge__svg"
          viewBox={`0 0 ${VIEW_WIDTH} ${VIEW_HEIGHT}`}
          role="img"
          aria-label={ariaLabel}
        >
          <path
            className={`fire-gauge__track${hasProjection ? '' : ' fire-gauge__track--missing'}`}
            d={arcPath(SWEEP)}
          />
          {hasProjection && percent > 0 ? (
            <path className="fire-gauge__progress" d={arcPath((SWEEP * percent) / 100)} />
          ) : null}
          <text className="fire-gauge__pct" x={CENTRE_X} y={CENTRE_Y} textAnchor="middle">
            {percent.toFixed(1)}%
          </text>
          <text
            className="fire-gauge__pct-label"
            x={CENTRE_X}
            y={CENTRE_Y + 22}
            textAnchor="middle"
          >
            FIRE achieved
          </text>
        </svg>
        {hasProjection ? null : <figcaption className="fire-gauge__note">{missingNote}</figcaption>}
      </figure>

      <ul className="fire-gauge__legend">
        {legend.map(item => (
          <li key={item.label} className="fire-gauge__legend-item">
            <span className="fire-gauge__legend-label">{item.label}</span>
            <span className="fire-gauge__legend-value">{item.value}</span>
          </li>
        ))}
      </ul>

      <div className="fire-gauge__age-row">
        <span>
          Age {currentAge ?? '—'} · Retire at {retirementAge ?? '—'}
        </span>
        {onEditRetirement ? (
          <EditIconButton
            label="Edit retirement settings"
            title="Edit retirement settings"
            onClick={onEditRetirement}
          />
        ) : null}
      </div>
    </div>
  )
}
