import { useEffect, useId, useState } from 'react'
import CurrencySelect from '../ui/CurrencySelect'
import FilterChip from '../ui/FilterChip'
import Input from '../ui/Input'
import Select from '../ui/Select'
import ModalForm from './ModalForm'
import { toInputValue, toNumberOrNull } from './numeric'
import './domain.css'

const TYPES = [
  { value: 'EQUITY', label: 'Equity' },
  { value: 'MUTUAL_FUND', label: 'Mutual fund' },
  { value: 'ETF', label: 'ETF' },
  { value: 'BONDS', label: 'Bonds' },
  { value: 'DEBT', label: 'Debt' },
  { value: 'FIXED_DEPOSITS', label: 'Fixed deposit' },
  { value: 'CASH_EQUIVALENT', label: 'Cash equivalent' },
  { value: 'RETIRALS', label: 'Retirals' },
]

const CATEGORIES = ['DOMESTIC', 'INTERNATIONAL', 'LIQUID', 'METALS']

const BLANK = {
  name: '',
  investmentType: 'EQUITY',
  investedValue: '',
  currentValue: '',
  currency: 'INR',
  categories: [],
  units: '',
  latestNav: '',
  source: 'MANUAL',
}

function seed(initial) {
  return {
    name: initial?.name ?? '',
    investmentType: initial?.investmentType || 'EQUITY',
    investedValue: toInputValue(initial?.investedValue),
    currentValue: toInputValue(initial?.currentValue),
    currency: initial?.currency || 'INR',
    categories: initial?.categories || [],
    units: toInputValue(initial?.units),
    latestNav: toInputValue(initial?.latestNav),
    source: initial?.source || 'MANUAL',
  }
}

/**
 * InvestmentFormModal — create/edit a holding (design.md §9.2/§11.4).
 * Fields: name, type, invested/current value, currency, category tags and the
 * MF-only units/NAV pair when the holding is a fund (type Mutual fund or a CAS
 * import). The parent owns the API call via `onSubmit(payload)`.
 */
export default function InvestmentFormModal({
  open,
  initial,
  onClose,
  onSubmit,
  submitting = false,
  error,
}) {
  const [form, setForm] = useState(BLANK)
  const [errors, setErrors] = useState({})
  const categoryGroupId = useId()

  useEffect(() => {
    if (!open) return
    setForm(seed(initial))
    setErrors({})
    // Re-seed whenever the modal opens or the edited record changes.
  }, [open, initial])

  const isFund = form.source === 'CAS_IMPORT' || form.investmentType === 'MUTUAL_FUND'

  const updateField = (field, value) => {
    setForm(current => ({ ...current, [field]: value }))
    if (errors[field]) setErrors(current => ({ ...current, [field]: undefined }))
  }

  const toggleCategory = category => {
    const categories = form.categories.includes(category)
      ? form.categories.filter(item => item !== category)
      : [...form.categories, category]
    updateField('categories', categories)
  }

  const validate = () => {
    const next = {}
    if (!form.name.trim()) next.name = 'Enter a name.'

    const invested = toNumberOrNull(form.investedValue)
    if (invested == null || invested < 0) next.investedValue = 'Enter a non-negative amount.'

    const current = toNumberOrNull(form.currentValue)
    if (current == null || current < 0) next.currentValue = 'Enter a non-negative amount.'

    if (isFund) {
      const units = toNumberOrNull(form.units)
      if (units != null && units < 0) next.units = 'Units cannot be negative.'
      const nav = toNumberOrNull(form.latestNav)
      if (nav != null && nav < 0) next.latestNav = 'NAV cannot be negative.'
    }

    setErrors(next)
    return Object.keys(next).length === 0
  }

  const handleSubmit = event => {
    event.preventDefault()
    if (!validate()) return

    const payload = {
      name: form.name.trim(),
      investmentType: form.investmentType,
      investedValue: toNumberOrNull(form.investedValue),
      currentValue: toNumberOrNull(form.currentValue),
      currency: form.currency,
      categories: form.categories,
    }
    if (isFund) {
      payload.units = toNumberOrNull(form.units)
      payload.latestNav = toNumberOrNull(form.latestNav)
    }
    onSubmit(payload)
  }

  const prefix = form.currency === 'INR' ? '₹' : undefined
  const suffix = form.currency === 'INR' ? undefined : form.currency

  return (
    <ModalForm
      open={open}
      title={initial ? 'Edit investment' : 'Add investment'}
      submitLabel={initial ? 'Save changes' : 'Add investment'}
      onClose={onClose}
      onSubmit={handleSubmit}
      submitting={submitting}
      error={error}
      wide
    >
      <div className="form-grid">
        <div className="domain-form__full">
          <Input
            label="Name"
            required
            value={form.name}
            onChange={event => updateField('name', event.target.value)}
            error={errors.name}
            placeholder="e.g. HDFC Nifty 50 Index Fund"
            autoComplete="off"
          />
        </div>

        <Select
          label="Type"
          required
          options={TYPES}
          value={form.investmentType}
          onChange={event => updateField('investmentType', event.target.value)}
        />

        <CurrencySelect
          value={form.currency}
          onChange={currency => updateField('currency', currency)}
        />

        <Input
          label="Invested value"
          type="number"
          min="0"
          step="0.01"
          inputMode="decimal"
          required
          prefix={prefix}
          suffix={suffix}
          value={form.investedValue}
          onChange={event => updateField('investedValue', event.target.value)}
          error={errors.investedValue}
        />

        <Input
          label="Current value"
          type="number"
          min="0"
          step="0.01"
          inputMode="decimal"
          required
          prefix={prefix}
          suffix={suffix}
          value={form.currentValue}
          onChange={event => updateField('currentValue', event.target.value)}
          error={errors.currentValue}
        />

        {isFund ? (
          <>
            <Input
              label="Units"
              type="number"
              min="0"
              step="0.001"
              inputMode="decimal"
              value={form.units}
              onChange={event => updateField('units', event.target.value)}
              error={errors.units}
              help="Mutual funds only. CAS imports update this automatically."
            />
            <Input
              label="Latest NAV"
              type="number"
              min="0"
              step="0.0001"
              inputMode="decimal"
              prefix={prefix}
              suffix={suffix}
              value={form.latestNav}
              onChange={event => updateField('latestNav', event.target.value)}
              error={errors.latestNav}
            />
          </>
        ) : null}

        <div className="domain-form__full domain-form__section">
          <span className="domain-form__section-title" id={`${categoryGroupId}-label`}>
            Categories
          </span>
          <div
            className="domain-form__chip-row"
            role="group"
            aria-labelledby={`${categoryGroupId}-label`}
          >
            {CATEGORIES.map(category => (
              <FilterChip
                key={category}
                active={form.categories.includes(category)}
                onClick={() => toggleCategory(category)}
              >
                {category}
              </FilterChip>
            ))}
          </div>
        </div>
      </div>
    </ModalForm>
  )
}
