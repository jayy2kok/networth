import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import PublicShell from '../components/layout/PublicShell'
import { ErrorState, EmptyState, Skeleton } from '../components'
import { listCalculators } from '../services/calculators'
import './CalculatorsIndexPage.css'

const CATEGORY_META = {
  RETIREMENT_SAVINGS: {
    label: 'Retirement & FIRE',
    blurb: 'Plan your corpus and retirement runway.',
  },
  LOANS_EMI: { label: 'Loans & EMI', blurb: 'Understand your monthly payments and interest.' },
  INVESTMENTS: { label: 'Investments', blurb: 'Project growth of your savings and SIPs.' },
  GOAL_PLANNING: { label: 'Goal planning', blurb: 'Work out what it takes to reach a goal.' },
  TAX_SALARY: { label: 'Tax & salary', blurb: 'Estimate taxes on salary and income.' },
}

const CATEGORY_ORDER = [
  'RETIREMENT_SAVINGS',
  'LOANS_EMI',
  'INVESTMENTS',
  'GOAL_PLANNING',
  'TAX_SALARY',
]

export default function CalculatorsIndexPage() {
  const [categories, setCategories] = useState([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState(null)
  const [reloadKey, setReloadKey] = useState(0)

  useEffect(() => {
    let cancelled = false
    setLoading(true)
    setError(null)
    listCalculators()
      .then(items => {
        if (cancelled) return
        const grouped = CATEGORY_ORDER.map(category => ({
          category,
          ...(CATEGORY_META[category] || { label: category, blurb: '' }),
          items: items.filter(item => item.category === category),
        })).filter(group => group.items.length > 0)
        setCategories(grouped)
      })
      .catch(err => {
        if (!cancelled) {
          setError(
            err.response?.data?.detail ||
              err.response?.data?.error ||
              'Could not load the calculator catalogue. Please try again.',
          )
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [reloadKey])

  return (
    <PublicShell>
      <header className="calculators-hero">
        <h1 className="calculators-hero__title">Free financial calculators</h1>
        <p className="calculators-hero__sub">
          Transparent, public tools for FIRE planning, EMIs and SIP growth — no sign-in needed,
          instant results.
        </p>
      </header>

      {loading && (
        <div className="calculators-grid calculators-grid--loading" aria-busy="true">
          {[0, 1, 2].map(n => (
            <div key={n} className="calculator-card">
              <Skeleton variant="title" className="calculator-card__skeleton-title" />
              <Skeleton variant="text" />
              <Skeleton variant="text" />
            </div>
          ))}
        </div>
      )}

      {!loading && error && (
        <ErrorState
          title="Couldn't load calculators"
          message={error}
          onRetry={() => setReloadKey(key => key + 1)}
        />
      )}

      {!loading && !error && categories.length === 0 && (
        <EmptyState
          title="No calculators yet"
          description="Public calculators will appear here as they are added."
        />
      )}

      {!loading &&
        !error &&
        categories.map(group => (
          <section key={group.category} className="calculators-section">
            <div className="calculators-section__head">
              <h2 className="calculators-section__title">{group.label}</h2>
              {group.blurb && <p className="calculators-section__blurb">{group.blurb}</p>}
            </div>
            <div className="calculators-grid">
              {group.items.map(item => (
                <Link
                  key={item.id}
                  to={`/calculators/${item.id}`}
                  className="calculator-card"
                  aria-label={`${item.name} — ${item.description}`}
                >
                  <span className="calculator-card__category">{group.label}</span>
                  <div className="calculator-card__header">
                    <h3 className="calculator-card__name">{item.name}</h3>
                    <span className="calculator-card__chevron" aria-hidden="true">
                      ›
                    </span>
                  </div>
                  <p className="calculator-card__desc">{item.description}</p>
                </Link>
              ))}
            </div>
          </section>
        ))}
    </PublicShell>
  )
}
