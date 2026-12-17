import { useEffect, useMemo, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import PublicShell from '../components/layout/PublicShell'
import { Button, ErrorState, Input, Skeleton, Select, Switch } from '../components'
import { executeCalculator, getCalculator } from '../services/calculators'
import { formatCurrency } from '../utils/formatCurrency'
import './CalculatorPage.css'

const NOT_FOUND_CODE = 'UNKNOWN_CALCULATOR'
const RATE_LIMITED_CODE = 'RATE_LIMITED'

/** Human-readable labels for the known result keys of the Phase 1 calculators. */
const RESULT_LABELS = {
  fireTarget: 'FIRE target',
  currentCorpus: 'Current corpus',
  fireGap: 'Gap to FIRE',
  fireProgressPercent: 'FIRE progress',
  yearsToFire: 'Years to FIRE',
  monthlyEmi: 'Monthly EMI',
  totalPayment: 'Total payment',
  totalInterest: 'Total interest paid',
  tenureMonths: 'Tenure',
  investedAmount: 'Total invested',
  futureValue: 'Future value',
  wealthGained: 'Wealth gained',
}

/** Falls back to a title-cased humanization of unknown camelCase result keys. */
function resultLabel(key) {
  if (RESULT_LABELS[key]) return RESULT_LABELS[key]
  return key.replace(/([a-z0-9])([A-Z])/g, '$1 $2').replace(/^./, char => char.toUpperCase())
}

/**
 * Coerces a string-encoded default (input_schema) into the typed value the
 * execution endpoint expects: numbers/currency/percent → Number, boolean →
 * Boolean, everything else passes through.
 */
function coerceDefault(field, raw) {
  if (raw === undefined || raw === null || raw === '') return ''
  switch (field.type) {
    case 'boolean':
      return raw === true || raw === 'true'
    default:
      return ['number', 'currency', 'percent'].includes(field.type) ? Number(raw) : raw
  }
}

/**
 * Formats a result value back to a display string. The public API returns
 * unformatted raw numbers; keys mark the unit — *Percent → %, yearsTo* →
 * "y", money keys → compact INR. Unknown keys fall back to the raw value.
 */
function formatResult(key, value) {
  if (value === null || value === undefined || value === '') return '—'
  if (typeof value === 'boolean') return value ? 'Yes' : 'No'
  const num = Number(value)
  if (Number.isNaN(num)) return String(value)
  const keyLower = key.toLowerCase()
  if (keyLower.includes('percent') || keyLower.includes('pct')) return `${num.toFixed(2)}%`
  if (keyLower.includes('years')) {
    return `${num.toLocaleString('en-IN', { maximumFractionDigits: 2 })} yr${
      Math.abs(num) === 1 ? '' : 's'
    }`
  }
  if (keyLower.includes('months')) {
    return `${num.toLocaleString('en-IN', { maximumFractionDigits: 0 })} month${
      Math.abs(num) === 1 ? '' : 's'
    }`
  }
  if (
    /(target|corpus|emi|interest|invested|future|gap|savings|payment|value|wealth|gained)/.test(
      keyLower,
    )
  ) {
    return formatCurrency(num)
  }
  return num.toLocaleString('en-IN', { maximumFractionDigits: 2 })
}

/** Picks the prefix/suffix/step for a field so the input matches its type. */
function fieldControlProps(field) {
  if (field.type === 'currency') return { prefix: '₹', step: 'any' }
  if (field.type === 'percent') return { suffix: '%', step: 'any' }
  if (field.type === 'number') {
    return field.unit ? { suffix: field.unit, step: 'any' } : { step: 'any' }
  }
  if (field.type === 'date') return { type: 'date' }
  return { step: 'any' }
}

export default function CalculatorPage() {
  const { slug } = useParams()
  const [definition, setDefinition] = useState(null)
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState(null)
  const [reloadKey, setReloadKey] = useState(0)
  const [values, setValues] = useState({})
  const [fieldErrors, setFieldErrors] = useState({})
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState(null)
  const [result, setResult] = useState(null)

  useEffect(() => {
    let cancelled = false
    setLoading(true)
    setLoadError(null)
    setResult(null)
    setFieldErrors({})
    setSubmitError(null)
    getCalculator(slug)
      .then(def => {
        if (cancelled) return
        setDefinition(def)
        const initial = {}
        def.inputSchema.forEach(field => {
          const raw = def.defaults?.[field.name]
          if (raw !== undefined && raw !== null && raw !== '') {
            initial[field.name] = coerceDefault(field, raw)
          }
        })
        setValues(initial)
      })
      .catch(err => {
        if (!cancelled) {
          setLoadError({
            code: err.response?.data?.code,
            detail: err.response?.data?.detail || 'Could not load this calculator.',
            notFound: err.response?.status === 404 || err.response?.data?.code === NOT_FOUND_CODE,
            rateLimited: err.response?.data?.code === RATE_LIMITED_CODE,
          })
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [slug, reloadKey])

  const inputFields = useMemo(() => definition?.inputSchema || [], [definition])

  const setField = (name, value) => {
    setValues(prev => ({ ...prev, [name]: value }))
    setFieldErrors(prev => ({ ...prev, [name]: undefined }))
    setSubmitError(null)
  }

  const handleSubmit = async event => {
    event.preventDefault()
    setSubmitting(true)
    setSubmitError(null)
    setResult(null)

    // Client-side presence of required fields (schema min/max still enforced
    // server-side; the backend 422 errors map back onto the form).
    const missing = {}
    inputFields.forEach(field => {
      if (field.required && (values[field.name] === '' || values[field.name] == null)) {
        missing[field.name] = 'This field is required.'
      }
    })
    if (Object.keys(missing).length > 0) {
      setFieldErrors(missing)
      setSubmitting(false)
      return
    }

    try {
      // Omit empty/blank values so optional fields fall back to their schema
      // defaults instead of being sent to the API as "" (422 on the server).
      const payload = {}
      inputFields.forEach(field => {
        const v = values[field.name]
        if (v !== '' && v != null) payload[field.name] = v
      })
      const execution = await executeCalculator(slug, payload)
      setResult(execution)
    } catch (err) {
      const data = err.response?.data || {}
      if (data.code === 'INVALID_ARGUMENTS' && Array.isArray(data.errors)) {
        const mapped = {}
        data.errors.forEach(e => {
          if (e.field) mapped[e.field] = e.message
        })
        setFieldErrors(mapped)
      }
      setSubmitError({
        code: data.code,
        detail:
          data.detail ||
          (data.code === RATE_LIMITED_CODE
            ? 'Too many requests. Wait a minute and try again.'
            : 'The calculation could not be completed. Please try again.'),
      })
    } finally {
      setSubmitting(false)
    }
  }

  if (loading) {
    return (
      <PublicShell>
        <div className="calculator-page" aria-busy="true">
          <Skeleton variant="title" className="calculator-page__title-skeleton" />
          <Skeleton variant="text" className="calculator-page__text-skeleton" />
          <div className="calculator-card">
            <Skeleton variant="title" />
            {[0, 1, 2, 3].map(n => (
              <Skeleton key={n} variant="text" className="calculator-page__field-skeleton" />
            ))}
          </div>
        </div>
      </PublicShell>
    )
  }

  // Unknown slug → friendly not-found (PUB-6).
  if (loadError?.notFound) {
    return (
      <PublicShell>
        <div className="calculator-page">
          <div className="calculator-notfound" role="alert">
            <div className="calculator-notfound__mark" aria-hidden="true">
              ₹
            </div>
            <h1 className="calculator-notfound__title">Calculator not found</h1>
            <p className="calculator-notfound__text">
              We couldn’t find “{slug}”. It may have been removed or renamed.
            </p>
            <Link to="/calculators" className="btn btn-primary">
              Browse all calculators
            </Link>
          </div>
        </div>
      </PublicShell>
    )
  }

  if (loadError) {
    return (
      <PublicShell>
        <div className="calculator-page">
          <ErrorState
            title={loadError.rateLimited ? 'Rate limit reached' : 'Could not load this calculator'}
            message={loadError.detail}
            onRetry={() => setReloadKey(key => key + 1)}
          />
        </div>
      </PublicShell>
    )
  }

  const resultEntries = result ? Object.entries(result.result || {}) : []

  return (
    <PublicShell>
      <div className="calculator-page">
        <nav className="calculator-page__crumbs" aria-label="Breadcrumb">
          <Link to="/calculators" className="calculator-page__crumb">
            Calculators
          </Link>
          <span className="calculator-page__crumb-sep" aria-hidden="true">
            /
          </span>
          <span className="calculator-page__crumb calculator-page__crumb--current">
            {definition.name}
          </span>
        </nav>

        <header className="calculator-page__header">
          <h1 className="calculator-page__title">{definition.name}</h1>
          <p className="calculator-page__desc">{definition.description}</p>
        </header>

        <div className="calculator-layout">
          <form
            className="calculator-card calculator-card--form"
            onSubmit={handleSubmit}
            noValidate
          >
            {inputFields.map(field => {
              const isBool = field.type === 'boolean'
              const isSelect = field.type === 'select'
              const value = values[field.name]
              const controlProps = fieldControlProps(field)
              return (
                <div key={field.name} className={isBool ? 'calculator-field--switch' : undefined}>
                  {isBool ? (
                    <Switch
                      id={`field-${field.name}`}
                      label={field.label}
                      checked={Boolean(value)}
                      onChange={checked => setField(field.name, checked)}
                    />
                  ) : isSelect ? (
                    <Select
                      id={`field-${field.name}`}
                      label={field.label}
                      required={field.required}
                      options={field.enum || []}
                      value={value || ''}
                      onChange={event => setField(field.name, event.target.value)}
                      error={fieldErrors[field.name]}
                      placeholder={field.required ? undefined : 'Not set'}
                    />
                  ) : (
                    <Input
                      id={`field-${field.name}`}
                      label={field.label}
                      type={controlProps.type || 'number'}
                      required={field.required}
                      value={value ?? ''}
                      min={field.min}
                      max={field.max}
                      onChange={event => setField(field.name, event.target.value)}
                      error={fieldErrors[field.name]}
                      suffix={controlProps.suffix}
                      prefix={controlProps.prefix}
                      step={controlProps.step}
                    />
                  )}
                </div>
              )
            })}

            {submitError && (
              <div className="calculator-form__error" role="alert">
                {submitError.detail}
              </div>
            )}

            <Button
              type="submit"
              loading={submitting}
              disabled={submitting}
              className="calculator-submit"
            >
              {submitting ? 'Calculating…' : 'Calculate'}
            </Button>
          </form>

          {result ? (
            <div className="calculator-card calculator-card--result" aria-live="polite">
              <h2 className="calculator-result__title">Result</h2>
              <dl className="calculator-result__list">
                {resultEntries.map(([key, value]) => (
                  <div key={key} className="calculator-result__row">
                    <dt className="calculator-result__key">{resultLabel(key)}</dt>
                    <dd className="calculator-result__value">{formatResult(key, value)}</dd>
                  </div>
                ))}
              </dl>
              {result.assumptions?.length > 0 && (
                <>
                  <h3 className="calculator-result__assumptions-title">Assumptions</h3>
                  <ul className="calculator-result__assumptions">
                    {result.assumptions.map(assumption => (
                      <li key={assumption}>{assumption}</li>
                    ))}
                  </ul>
                </>
              )}
            </div>
          ) : (
            <div className="calculator-card calculator-card--result calculator-card--placeholder">
              <span className="calculator-result__placeholder-icon" aria-hidden="true">
                =
              </span>
              <p className="calculator-result__placeholder">
                Fill in the form and press Calculate to see the result and assumptions.
              </p>
            </div>
          )}
        </div>
      </div>
    </PublicShell>
  )
}
