import { useEffect, useId, useState } from 'react'
import CurrencySelect from '../ui/CurrencySelect'
import Input from '../ui/Input'
import Select from '../ui/Select'
import Switch from '../ui/Switch'
import ModalForm from './ModalForm'
import { toInputValue, toNumberOrNull } from './numeric'
import './domain.css'

const CATEGORIES = [
  { value: 'NEED', label: 'Need' },
  { value: 'WANT', label: 'Want' },
  { value: 'SAVINGS', label: 'Savings / SIP' },
]

const FREQUENCIES = [
  { value: 'MONTHLY', label: 'Monthly' },
  { value: 'QUARTERLY', label: 'Quarterly' },
  { value: 'HALF_YEARLY', label: 'Half-yearly' },
  { value: 'YEARLY', label: 'Yearly' },
]

const BLANK = {
  name: '',
  category: 'NEED',
  amount: '',
  currency: 'INR',
  frequency: 'MONTHLY',
  includeInRunway: true,
  includeInFIRE: true,
}

function seed(initial) {
  return {
    name: initial?.name ?? '',
    category: initial?.category || 'NEED',
    amount: toInputValue(initial?.amount),
    currency: initial?.currency || 'INR',
    frequency: initial?.frequency || 'MONTHLY',
    includeInRunway: initial?.includeInRunway ?? true,
    includeInFIRE: initial?.includeInFIRE ?? true,
  }
}

/**
 * ExpenseFormModal — expense create/edit with the §9.2 field set. The parent
 * owns the API call via `onSubmit(payload)`.
 */
export default function ExpenseFormModal({
  open,
  initial,
  onClose,
  onSubmit,
  submitting = false,
  error,
}) {
  const [form, setForm] = useState(BLANK)
  const [errors, setErrors] = useState({})
  const fieldId = useId()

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

    const amount = toNumberOrNull(form.amount)
    if (amount == null || amount <= 0) next.amount = 'Enter an amount greater than zero.'

    setErrors(next)
    return Object.keys(next).length === 0
  }

  const handleSubmit = event => {
    event.preventDefault()
    if (!validate()) return

    onSubmit({
      name: form.name.trim(),
      category: form.category,
      amount: toNumberOrNull(form.amount),
      currency: form.currency,
      frequency: form.frequency,
      includeInRunway: form.includeInRunway,
      includeInFIRE: form.includeInFIRE,
      isProjected: initial?.isProjected ?? false,
    })
  }

  const prefix = form.currency === 'INR' ? '₹' : undefined
  const suffix = form.currency === 'INR' ? undefined : form.currency

  return (
    <ModalForm
      open={open}
      title={initial ? 'Edit expense' : 'Add expense'}
      submitLabel={initial ? 'Save changes' : 'Add expense'}
      onClose={onClose}
      onSubmit={handleSubmit}
      submitting={submitting}
      error={error}
    >
      <div className="form-grid">
        <div className="domain-form__full">
          <Input
            label="Name"
            required
            value={form.name}
            onChange={event => updateField('name', event.target.value)}
            error={errors.name}
            placeholder="e.g. Groceries"
            autoComplete="off"
          />
        </div>

        <Select
          label="Category"
          required
          options={CATEGORIES}
          value={form.category}
          onChange={event => updateField('category', event.target.value)}
          help="Savings / SIP entries are investment commitments, not spending."
        />

        <Select
          label="Frequency"
          required
          options={FREQUENCIES}
          value={form.frequency}
          onChange={event => updateField('frequency', event.target.value)}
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

        <CurrencySelect
          value={form.currency}
          onChange={currency => updateField('currency', currency)}
        />

        <div className="domain-form__full domain-form__toggle">
          <Switch
            id={`${fieldId}-runway`}
            checked={form.includeInRunway}
            onChange={checked => updateField('includeInRunway', checked)}
            label="Include in runway"
          />
          <p className="domain-form__toggle-help">
            Runway compares liquid assets against essential monthly spending.
          </p>
        </div>

        <div className="domain-form__full domain-form__toggle">
          <Switch
            id={`${fieldId}-fire`}
            checked={form.includeInFIRE}
            onChange={checked => updateField('includeInFIRE', checked)}
            label="Include in FIRE target"
          />
          <p className="domain-form__toggle-help">
            The FIRE target is 25× annual expenses counted toward FIRE.
          </p>
        </div>
      </div>
    </ModalForm>
  )
}
