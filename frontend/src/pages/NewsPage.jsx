import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import {
  Badge,
  Button,
  EmptyState,
  ErrorState,
  FilterChip,
  FilterChipRow,
  Modal,
  NewsCard,
  Skeleton,
  Spinner,
  useToast,
} from '../components'
import { relativeTime } from '../components/domain/formatDates'
import { useAuth } from '../context/AuthContext'
import { getNews, refreshNews, setPinned } from '../services/news'
import { weightText } from '../components/domain/NewsCard'
import './NewsPage.css'

const HIGH_IMPACT_SCORE = 70

const FILTERS = [
  { id: 'all', label: 'All' },
  { id: 'pinned', label: 'Pinned' },
  { id: 'high', label: 'High impact' },
  { id: 'bullish', label: 'Bullish' },
  { id: 'neutral', label: 'Neutral' },
  { id: 'caution', label: 'Caution' },
]

const SENTIMENTS = {
  BULLISH: { label: 'Bullish', variant: 'positive' },
  NEUTRAL: { label: 'Neutral', variant: 'info' },
  BEARISH: { label: 'Caution', variant: 'negative' },
}

const STANCES = { BUY: 'positive', HOLD: 'warning', SELL: 'negative' }

const STATUS_META = {
  COMPLETED: { label: 'Analysis ready', variant: 'positive' },
  PENDING: { label: 'Analysis pending', variant: 'info' },
  NOT_CONFIGURED: { label: 'AI analysis off', variant: 'warning' },
  PAYWALLED: { label: 'Paywalled', variant: 'warning' },
  FAILED: { label: 'Analysis failed', variant: 'negative' },
}

function matchesFilter(item, filter) {
  switch (filter) {
    case 'pinned':
      return Boolean(item.pinned)
    case 'high':
      return (item.relevanceScore ?? 0) >= HIGH_IMPACT_SCORE
    case 'bullish':
      return item.sentiment === 'BULLISH'
    case 'neutral':
      return item.sentiment === 'NEUTRAL'
    case 'caution':
      return item.sentiment === 'BEARISH'
    default:
      return true
  }
}

function AnalysisStatus({ item, retrying, onRetry, isDemo }) {
  switch (item.analysisStatus) {
    case 'PENDING':
      return (
        <div className="news-detail__state" role="status">
          <Spinner size="sm" label="Analysis pending" />
          <p>Analysis is queued for the next refresh. Check back after a manual refresh.</p>
        </div>
      )
    case 'NOT_CONFIGURED':
      return (
        <div className="news-detail__state news-detail__state--notice">
          <p>AI analysis is off — the news analyzer API key is not configured on the server.</p>
        </div>
      )
    case 'PAYWALLED':
      return (
        <div className="news-detail__state news-detail__state--notice">
          <p>This article is paywalled, so AI analysis is unavailable.</p>
        </div>
      )
    case 'FAILED':
      return (
        <div className="news-detail__state news-detail__state--error" role="alert">
          <p>{item.errorMessage || 'Analysis failed for this article. Refresh to try again.'}</p>
          <Button
            variant="secondary"
            size="sm"
            onClick={onRetry}
            loading={retrying}
            disabled={isDemo}
            title={isDemo ? 'Disabled in demo mode' : undefined}
          >
            Retry analysis
          </Button>
        </div>
      )
    default:
      return null
  }
}

function ArticleDetail({ item, onClose, onPin, pinning, onRetry, retrying, isDemo }) {
  const sentiment = SENTIMENTS[item.sentiment]
  const status = STATUS_META[item.analysisStatus]

  return (
    <Modal open title="Article detail" onClose={onClose} size="wide">
      <div className="news-detail">
        <div className="news-detail__meta">
          <span className="news-detail__source">{item.source}</span>
          {item.publishedAt ? (
            <>
              <span aria-hidden="true">·</span>
              <time dateTime={item.publishedAt}>{relativeTime(item.publishedAt)}</time>
            </>
          ) : null}
          {status ? <Badge variant={status.variant}>{status.label}</Badge> : null}
        </div>

        <h3 className="news-detail__title">
          <a href={item.link} target="_blank" rel="noopener noreferrer">
            {item.title}
          </a>
        </h3>

        <div className="news-detail__row">
          <Button
            variant="secondary"
            size="sm"
            onClick={() => onPin(item)}
            loading={pinning === item.id}
            aria-pressed={Boolean(item.pinned)}
          >
            {item.pinned ? 'Unpin article' : 'Pin article'}
          </Button>
          {sentiment ? <Badge variant={sentiment.variant}>{sentiment.label}</Badge> : null}
          {item.relevanceScore != null ? (
            <span className="news-detail__score">Relevance {item.relevanceScore}</span>
          ) : null}
        </div>

        <AnalysisStatus item={item} retrying={retrying} onRetry={onRetry} isDemo={isDemo} />

        {item.summary ? (
          <section className="news-detail__section">
            <h4>Feed summary</h4>
            <p>{item.summary}</p>
          </section>
        ) : null}

        {item.analysisSummary ? (
          <section className="news-detail__section">
            <h4>Analysis</h4>
            <p>{item.analysisSummary}</p>
          </section>
        ) : null}

        {item.affectedHoldings?.length > 0 ? (
          <section className="news-detail__section">
            <h4>Affected holdings</h4>
            <ul className="news-detail__holdings">
              {item.affectedHoldings.map(holding => {
                const weight = weightText(holding.weight)
                return (
                  <li key={`${holding.holding}-${holding.stance}`} className="news-detail__holding">
                    <div className="news-detail__row">
                      <Badge variant={STANCES[holding.stance] || 'default'}>{holding.stance}</Badge>
                      <strong>{holding.holding}</strong>
                      {weight ? (
                        <span className="news-detail__weight">{weight} of portfolio</span>
                      ) : null}
                      {holding.horizon ? (
                        <span className="news-detail__horizon">{holding.horizon}</span>
                      ) : null}
                    </div>
                    {holding.hypothesis ? <p>{holding.hypothesis}</p> : null}
                  </li>
                )
              })}
            </ul>
          </section>
        ) : null}

        {item.evidence?.length > 0 ? (
          <section className="news-detail__section">
            <h4>Evidence from the article</h4>
            <ul className="news-detail__evidence">
              {[...new Set(item.evidence)].map(quote => (
                <li key={quote}>{quote}</li>
              ))}
            </ul>
          </section>
        ) : null}

        {item.caveats ? (
          <section className="news-detail__section">
            <h4>Caveats</h4>
            <p className="news-detail__caveat">{item.caveats}</p>
          </section>
        ) : null}

        <div className="news-detail__footer">
          <a href={item.link} target="_blank" rel="noopener noreferrer">
            Read full article ↗
          </a>
        </div>
      </div>
    </Modal>
  )
}

export default function NewsPage() {
  const { isDemo } = useAuth()
  const { toast } = useToast()
  const [items, setItems] = useState([])
  const [loading, setLoading] = useState(true)
  const [refreshing, setRefreshing] = useState(false)
  const [retrying, setRetrying] = useState(false)
  const [pinning, setPinning] = useState(null)
  const [error, setError] = useState(null)
  const [filter, setFilter] = useState('all')
  const [selectedId, setSelectedId] = useState(null)
  const reloadTimer = useRef(null)

  const load = useCallback(async () => {
    try {
      setError(null)
      setItems(await getNews())
    } catch (e) {
      setError(e.response?.data?.error || e.message)
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    load()
  }, [load])

  useEffect(
    () => () => {
      if (reloadTimer.current) {
        reloadTimer.current.forEach(id => window.clearTimeout(id))
      }
    },
    [],
  )

  const scheduleReload = useCallback(
    (delays = [15000, 40000, 75000]) => {
      if (reloadTimer.current) {
        reloadTimer.current.forEach(id => window.clearTimeout(id))
      }
      reloadTimer.current = delays.map(delay =>
        window.setTimeout(() => {
          load()
        }, delay),
      )
    },
    [load],
  )

  const handleRefresh = async () => {
    setRefreshing(true)
    try {
      await refreshNews()
      toast('Refresh started — new signals will appear shortly.', 'success')
      scheduleReload()
    } catch (e) {
      toast(e.response?.data?.error || 'Could not start a refresh.', 'error')
    } finally {
      setRefreshing(false)
    }
  }

  const handleRetryAnalysis = async () => {
    setRetrying(true)
    try {
      await refreshNews()
      toast('Analysis retry started — this can take a minute.', 'success')
      scheduleReload()
    } catch (e) {
      toast(e.response?.data?.error || 'Could not retry the analysis.', 'error')
    } finally {
      setRetrying(false)
    }
  }

  const handlePin = async item => {
    setPinning(item.id)
    try {
      const updated = await setPinned(item.id, !item.pinned)
      setItems(previous => previous.map(entry => (entry.id === updated.id ? updated : entry)))
      toast(updated.pinned ? 'Article pinned' : 'Article unpinned', 'success')
    } catch (e) {
      toast(e.response?.data?.error || 'Could not update the pin.', 'error')
    } finally {
      setPinning(null)
    }
  }

  const lastUpdated = useMemo(
    () =>
      items.reduce((latest, item) => {
        const value = item.fetchedAt ? new Date(item.fetchedAt).getTime() : 0
        return Number.isNaN(value) ? latest : Math.max(latest, value)
      }, 0),
    [items],
  )

  const visible = useMemo(() => items.filter(item => matchesFilter(item, filter)), [items, filter])

  const selected = items.find(item => item.id === selectedId) || null

  return (
    <div className="news-page">
      <div className="page-header news-page__header">
        <div>
          <div className="page-title">News</div>
          <div className="page-meta">
            Portfolio-relevant signals and analysis
            {lastUpdated ? ` · Updated ${relativeTime(lastUpdated)}` : ''}
          </div>
        </div>
        <div className="news-page__actions">
          <Button
            onClick={handleRefresh}
            loading={refreshing}
            disabled={isDemo}
            title={isDemo ? 'Disabled in demo mode' : undefined}
          >
            {refreshing ? 'Starting…' : 'Refresh'}
          </Button>
        </div>
      </div>

      {isDemo ? (
        <div className="demo-notice" role="note">
          Live news refresh is disabled in demo mode. Preloaded portfolio signals can still be
          filtered and pinned.
        </div>
      ) : null}

      <div className="news-page__filters">
        <FilterChipRow label="Filter news">
          {FILTERS.map(option => (
            <FilterChip
              key={option.id}
              active={filter === option.id}
              onClick={() => setFilter(option.id)}
              title={
                option.id === 'high' ? `Relevance score ${HIGH_IMPACT_SCORE} or higher` : undefined
              }
            >
              {option.label}
            </FilterChip>
          ))}
        </FilterChipRow>
      </div>

      {loading ? (
        <div className="news-grid" aria-busy="true">
          {[0, 1, 2].map(key => (
            <div key={key} className="card news-page__skeleton" aria-hidden="true">
              <Skeleton variant="title" />
              <Skeleton variant="text" />
              <Skeleton variant="text" />
              <Skeleton variant="card" />
            </div>
          ))}
        </div>
      ) : error ? (
        <ErrorState
          title="News unavailable"
          message="We could not load your news feed. Please try again."
          onRetry={load}
        />
      ) : visible.length === 0 ? (
        items.length === 0 ? (
          <EmptyState
            icon="📰"
            title="No signals yet"
            description="No signals yet. Refresh or check your feeds."
            action={
              <Button
                onClick={handleRefresh}
                loading={refreshing}
                disabled={isDemo}
                title={isDemo ? 'Disabled in demo mode' : undefined}
              >
                Refresh news
              </Button>
            }
          />
        ) : (
          <EmptyState
            icon="◇"
            title="No matching signals"
            description="No news matches the current filter."
            action={
              <Button variant="secondary" onClick={() => setFilter('all')}>
                Show all
              </Button>
            }
          />
        )
      ) : (
        <div className="news-grid">
          {visible.map(item => (
            <NewsCard
              key={item.id}
              item={item}
              onPin={handlePin}
              pinning={pinning}
              onOpenDetail={() => setSelectedId(item.id)}
            />
          ))}
        </div>
      )}

      {selected ? (
        <ArticleDetail
          item={selected}
          onClose={() => setSelectedId(null)}
          onPin={handlePin}
          pinning={pinning}
          onRetry={handleRetryAnalysis}
          retrying={retrying}
          isDemo={isDemo}
        />
      ) : null}
    </div>
  )
}
