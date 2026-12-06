import { useEffect, useState } from 'react'
import CurrencySelect from '../ui/CurrencySelect'
import Input from '../ui/Input'
import Select from '../ui/Select'
import ModalForm from './ModalForm'
import { toInputValue, toNumberOrNull } from './numeric'
import './domain.css'

const SOURCES = [
  { value: 'SALARY', label: 'Salary' },
  { value: 'BUSINESS', label: 'Business' },
  { value: 'RENTAL', label: 'Rental' },
  { value: 'DIVIDEND', label: 'Dividend' },
  { value: 'INTEREST', label: 'Interest' },
  { value: 'OTHER', label: 'Other' },
]

const FREQUENCIES = [
  { value: 'MONTHLY', label: 'Monthly' },
  { value: 'QUARTERLY', label: 'Quarterly' },
  { value: 'HALF_YEARLY', label: 'Half-yearly' },
  { value: 'YEARLY', label: 'Yearly' },
  { value: 'BI_WEEKLY', label: 'Bi-weekly' },
  { value: 'WEEKLY', label: 'Weekly' },
]

const BLANK = {
  source: 'SALARY',
  amount: '',
  currency: 'INR',
  frequency: 'MONTHLY',
}

function seed(initial) {
  return {
    source: initial?.source || 'SALARY',
    amount: toInputValue(initial?.amount),
    currency: initial?.currency || 'INR',
    frequency: initial?.frequency || 'MONTHLY',
  }
}

/**
 * IncomeFormModal — income source create/edit (design.md §9.2/§11.6).
 * The parent owns the API call via `onSubmit(payload)`.
 */
export default function IncomeFormModal({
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

  const handleSubmit = event => {
    event.preventDefault()

    const amount = toNumberOrNull(form.amount)
    if (amount == null || amount <= 0) {
      setErrors({ amount: 'Enter an amount greater than zero.' })
      return
    }

    onSubmit({
      source: form.source,
      amount,
      currency: form.currency,
      frequency: form.frequency,
    })
  }

  const prefix = form.currency === 'INR' ? '₹' : undefined
  const suffix = form.currency === 'INR' ? undefined : form.currency

  return (
    <ModalForm
      open={open}
      title={initial ? 'Edit income' : 'Add income'}
      submitLabel={initial ? 'Save changes' : 'Add income'}
      onClose={onClose}
      onSubmit={handleSubmit}
      submitting={submitting}
      error={error}
    >
      <div className="form-grid">
        <Select
          label="Source"
          required
          options={SOURCES}
          value={form.source}
          onChange={event => updateField('source', event.target.value)}
        />

        <CurrencySelect
          value={form.currency}
          onChange={currency => updateField('currency', currency)}
        />

        <Input
          label="Amount"
          type="number"
          min="0"
          step="0.01"
          inputMode="decimal"
          required
          prefix={prefix}
          suffix={suffix}
          value={form.amount}
          onChange={event => updateField('amount', event.target.value)}
          error={errors.amount}
        />

        <Select
          label="Frequency"
          required
          options={FREQUENCIES}
          value={form.frequency}
          onChange={event => updateField('frequency', event.target.value)}
          help="Amounts are normalised to monthly and annual totals."
        />
      </div>
    </ModalForm>
  )
}
