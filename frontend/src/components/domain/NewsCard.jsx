import Badge from '../ui/Badge'
import { relativeTime } from './formatDates'
import './domain.css'

const STANCE_VARIANTS = { BUY: 'positive', HOLD: 'warning', SELL: 'negative' }
const SENTIMENT_VARIANTS = { BULLISH: 'positive', NEUTRAL: 'info', BEARISH: 'negative' }

/* Bootstrap Icons "pin" / "pin-fill" (MIT, icons.getbootstrap.com). */
function PinIcon({ filled }) {
  return (
    <svg
      aria-hidden="true"
      width="14"
      height="14"
      viewBox="0 0 16 16"
      fill={filled ? 'currentColor' : 'none'}
      stroke={filled ? 'none' : 'currentColor'}
      strokeWidth="1.1"
      strokeLinejoin="round"
    >
      {filled ? (
        <path d="M4.146.146A.5.5 0 0 1 4.5 0h7a.5.5 0 0 1 .5.5c0 .68-.342 1.174-.646 1.479-.126.125-.25.224-.354.298v4.431l.078.048c.203.127.476.314.751.555C12.36 7.775 13 8.527 13 9.5a.5.5 0 0 1-.5.5h-4v4.5c0 .276-.224 1.5-.5 1.5s-.5-1.224-.5-1.5V10h-4a.5.5 0 0 1-.5-.5c0-.973.64-1.725 1.17-2.189A6 6 0 0 1 5 6.708V2.277a3 3 0 0 1-.354-.298C4.342 1.674 4 1.179 4 .5a.5.5 0 0 1 .146-.354" />
      ) : (
        <path d="M4.146.146A.5.5 0 0 1 4.5 0h7a.5.5 0 0 1 .5.5c0 .68-.342 1.174-.646 1.479-.126.125-.25.224-.354.298v4.431l.078.048c.203.127.476.314.751.555C12.36 7.775 13 8.527 13 9.5a.5.5 0 0 1-.5.5h-4v4.5c0 .276-.224 1.5-.5 1.5s-.5-1.224-.5-1.5V10h-4a.5.5 0 0 1-.5-.5c0-.973.64-1.725 1.17-2.189A6 6 0 0 1 5 6.708V2.277a3 3 0 0 1-.354-.298C4.342 1.674 4 1.179 4 .5a.5.5 0 0 1 .146-.354m1.58 1.408-.002-.001zm-.002-.001.002.001A.5.5 0 0 1 6 2v5a.5.5 0 0 1-.276.447h-.002l-.012.007-.054.03a5 5 0 0 0-.827.58c-.318.278-.585.596-.725.936h7.792c-.14-.34-.407-.658-.725-.936a5 5 0 0 0-.881-.61l-.012-.006h-.002A.5.5 0 0 1 10 7V2a.5.5 0 0 1 .295-.458 1.8 1.8 0 0 0 .351-.271c.08-.08.155-.17.214-.271H5.14q.091.15.214.271a1.8 1.8 0 0 0 .37.282" />
      )}
    </svg>
  )
}

const STATUS_NOTES = {
  NOT_CONFIGURED: 'AI analysis is off. The news analyzer API key is not configured on the server.',
  PAYWALLED: 'This article is paywalled, so analysis is unavailable.',
  FAILED: 'Analysis failed for this article. Refresh to try again.',
  PENDING: 'Analysis is queued for the next refresh.',
}

function stanceVariant(stance) {
  return STANCE_VARIANTS[stance] || 'default'
}

/** API `weight` is already a percentage (0–100); null when unmatched. */
export function weightText(weight) {
  const value = Number(weight)
  if (weight == null || weight === '' || Number.isNaN(value)) return null
  return `${value.toFixed(1)}%`
}

/**
 * NewsCard — portfolio news signal (design.md §9.2/§11.7). The parent owns
 * pinning and detail navigation; the title and footer both open the detail.
 */
export default function NewsCard({ item, onPin, pinning = null, onOpenDetail }) {
  const note = item.errorMessage || STATUS_NOTES[item.analysisStatus]
  const chips = [...new Set([...(item.matchedHoldings || []), ...(item.matchedTopics || [])])]
  const topics = new Set(item.matchedTopics || [])
  const openDetail = onOpenDetail ? () => onOpenDetail(item) : null

  return (
    <article className={`card news-card${item.pinned ? ' news-card--pinned' : ''}`}>
      <div className="news-meta">
        <span className="news-source">{item.source}</span>
        {item.publishedAt ? (
          <>
            <span className="news-dot" aria-hidden="true">
              ·
            </span>
            <time dateTime={item.publishedAt}>{relativeTime(item.publishedAt)}</time>
          </>
        ) : null}
        {onPin ? (
          <button
            type="button"
            className={`news-pin${item.pinned ? ' active' : ''}`}
            onClick={() => onPin(item)}
            disabled={pinning === item.id}
            aria-pressed={Boolean(item.pinned)}
            aria-label={item.pinned ? 'Unpin article' : 'Pin article'}
            title={item.pinned ? 'Unpin article' : 'Pin article'}
          >
            <PinIcon filled={Boolean(item.pinned)} />
          </button>
        ) : null}
      </div>

      {openDetail ? (
        <button type="button" className="news-title news-title--button" onClick={openDetail}>
          {item.title}
        </button>
      ) : (
        <a className="news-title" href={item.link} target="_blank" rel="noopener noreferrer">
          {item.title}
        </a>
      )}

      {chips.length > 0 ? (
        <div className="news-chips">
          {chips.map(chip => (
            <span key={chip} className={`news-chip${topics.has(chip) ? ' news-chip--topic' : ''}`}>
              {chip}
            </span>
          ))}
        </div>
      ) : null}

      {item.sentiment ? (
        <Badge variant={SENTIMENT_VARIANTS[item.sentiment] || 'default'} className="news-sentiment">
          {item.sentiment}
        </Badge>
      ) : null}

      {item.analysisSummary ? <p className="news-summary">{item.analysisSummary}</p> : null}
      {note ? <p className="news-note">{note}</p> : null}

      {item.affectedHoldings?.length > 0 ? (
        <>
          <h3 className="news-holdings-label">Affected holdings</h3>
          <ul className="news-holdings">
            {item.affectedHoldings.map(holding => {
              const weight = weightText(holding.weight)
              return (
                <li key={`${holding.holding}-${holding.stance}`} className="news-holding">
                  <div className="news-holding-head">
                    <Badge variant={stanceVariant(holding.stance)}>{holding.stance}</Badge>
                    <strong>{holding.holding}</strong>
                    {weight ? <span className="news-weight">{weight} of portfolio</span> : null}
                    {holding.horizon ? (
                      <span className="news-horizon">{holding.horizon}</span>
                    ) : null}
                  </div>
                  {holding.hypothesis ? <p>{holding.hypothesis}</p> : null}
                </li>
              )
            })}
          </ul>
        </>
      ) : null}

      {item.evidence?.length > 0 ? (
        <details className="news-evidence">
          <summary>Evidence from the article</summary>
          <ul>
            {[...new Set(item.evidence)].map(quote => (
              <li key={quote}>{quote}</li>
            ))}
          </ul>
        </details>
      ) : null}

      {item.caveats ? <p className="news-caveats">{item.caveats}</p> : null}

      <div className="news-footer">
        {openDetail ? (
          <button type="button" className="news-open" onClick={openDetail}>
            View analysis
          </button>
        ) : (
          <a href={item.link} target="_blank" rel="noopener noreferrer">
            Read source ↗
          </a>
        )}
      </div>
    </article>
  )
}
