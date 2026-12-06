import { useEffect, useState } from 'react'
import CurrencySelect from '../ui/CurrencySelect'
import DatePicker from '../ui/DatePicker'
import Input from '../ui/Input'
import Select from '../ui/Select'
import ModalForm from './ModalForm'
import { toInputValue, toNumberOrNull } from './numeric'
import './domain.css'

const TYPES = [
  { value: 'HOME_LOAN', label: 'Home loan' },
  { value: 'PERSONAL_LOAN', label: 'Personal loan' },
  { value: 'CAR_LOAN', label: 'Car loan' },
  { value: 'EDUCATION_LOAN', label: 'Education loan' },
  { value: 'OTHER', label: 'Other' },
]

const LOAN_TYPES = [
  { value: 'REGULAR', label: 'Regular' },
  { value: 'OD', label: 'Overdraft (OD)' },
]

const BLANK = {
  name: '',
  type: 'HOME_LOAN',
  outstandingAmount: '',
  emi: '',
  roi: '',
  loanType: 'REGULAR',
  currency: 'INR',
  firstEmiDate: '',
  tenureYears: '',
  remainingEmis: '',
}

function seed(initial) {
  return {
    name: initial?.name ?? '',
    type: initial?.type || 'HOME_LOAN',
    outstandingAmount: toInputValue(initial?.outstandingAmount),
    emi: toInputValue(initial?.emi),
    roi: toInputValue(initial?.roi),
    loanType: initial?.loanType || 'REGULAR',
    currency: initial?.currency || 'INR',
    firstEmiDate: initial?.firstEmiDate || '',
    tenureYears: toInputValue(initial?.tenureYears),
    remainingEmis: toInputValue(initial?.remainingEmis),
  }
}

/**
 * LiabilityFormModal — liability create/edit with the DATA-3 field set
 * (design.md §9.2/§11.5). The parent owns the API call.
 */
export default function LiabilityFormModal({
  open,
  initial,
  onClose,
  onSubmit,
  submitting = false,
  error,
}) {
  const [form, setForm] = useState(BLANK)
  const [errors, setErrors] = useState({})

  useEffect(() => {
    if (!open) return
    setForm(seed(initial))
    setErrors({})
  }, [open, initial])

  const updateField = (field, value) => {
    setForm(current => ({ ...current, [field]: value }))
    if (errors[field]) setErrors(current => ({ ...current, [field]: undefined }))
  }

  const validate = () => {
    const next = {}
    if (!form.name.trim()) next.name = 'Enter a name.'

    const outstanding = toNumberOrNull(form.outstandingAmount)
    if (outstanding == null || outstanding <= 0) {
      next.outstandingAmount = 'Enter the outstanding amount.'
    }

    const emi = toNumberOrNull(form.emi)
    if (emi != null && emi < 0) next.emi = 'EMI cannot be negative.'

    const roi = toNumberOrNull(form.roi)
    if (roi != null && (roi < 0 || roi > 100)) next.roi = 'Enter a rate between 0 and 100.'

    const tenure = toNumberOrNull(form.tenureYears)
    if (tenure != null && (tenure < 0 || !Number.isInteger(tenure))) {
      next.tenureYears = 'Enter whole years.'
    }

    const remaining = toNumberOrNull(form.remainingEmis)
    if (remaining != null && (remaining < 0 || !Number.isInteger(remaining))) {
      next.remainingEmis = 'Enter a whole number of EMIs.'
    }

    setErrors(next)
    return Object.keys(next).length === 0
  }

  const handleSubmit = event => {
    event.preventDefault()
    if (!validate()) return

    onSubmit({
      name: form.name.trim(),
      type: form.type,
      outstandingAmount: toNumberOrNull(form.outstandingAmount),
      emi: toNumberOrNull(form.emi),
      roi: toNumberOrNull(form.roi),
      loanType: form.loanType,
      currency: form.currency,
      firstEmiDate: form.firstEmiDate || null,
      tenureYears: toNumberOrNull(form.tenureYears),
      remainingEmis: toNumberOrNull(form.remainingEmis),
    })
  }

  const prefix = form.currency === 'INR' ? '₹' : undefined
  const suffix = form.currency === 'INR' ? undefined : form.currency

  return (
    <ModalForm
      open={open}
      title={initial ? 'Edit liability' : 'Add liability'}
      submitLabel={initial ? 'Save changes' : 'Add liability'}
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
            placeholder="e.g. Bank of India home loan"
            autoComplete="off"
          />
        </div>

        <Select
          label="Type"
          required
          options={TYPES}
          value={form.type}
          onChange={event => updateField('type', event.target.value)}
        />

        <Select
          label="Loan type"
          required
          options={LOAN_TYPES}
          value={form.loanType}
          onChange={event => updateField('loanType', event.target.value)}
          help="Overdraft facilities are revolving; regular loans have a fixed EMI."
        />

        <Input
          label="Outstanding amount"
          type="number"
          min="0"
          step="0.01"
          inputMode="decimal"
          required
          prefix={prefix}
          suffix={suffix}
          value={form.outstandingAmount}
          onChange={event => updateField('outstandingAmount', event.target.value)}
          error={errors.outstandingAmount}
        />

        <Input
          label="Monthly EMI"
          type="number"
          min="0"
          step="0.01"
          inputMode="decimal"
          prefix={prefix}
          suffix={suffix}
          value={form.emi}
          onChange={event => updateField('emi', event.target.value)}
          error={errors.emi}
        />

        <Input
          label="Interest rate"
          type="number"
          min="0"
          max="100"
          step="0.01"
          inputMode="decimal"
          suffix="%"
          value={form.roi}
          onChange={event => updateField('roi', event.target.value)}
          error={errors.roi}
        />

        <CurrencySelect
          value={form.currency}
          onChange={currency => updateField('currency', currency)}
        />

        <DatePicker
          label="First EMI date"
          value={form.firstEmiDate}
          onChange={event => updateField('firstEmiDate', event.target.value)}
        />

        <Input
          label="Tenure (years)"
          type="number"
          min="0"
          step="1"
          inputMode="numeric"
          value={form.tenureYears}
          onChange={event => updateField('tenureYears', event.target.value)}
          error={errors.tenureYears}
        />

        <Input
          label="Remaining EMIs"
          type="number"
          min="0"
          step="1"
          inputMode="numeric"
          value={form.remainingEmis}
          onChange={event => updateField('remainingEmis', event.target.value)}
          error={errors.remainingEmis}
        />
      </div>
    </ModalForm>
  )
}
