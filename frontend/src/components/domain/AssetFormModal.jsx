import { useEffect, useState } from 'react'
import CurrencySelect from '../ui/CurrencySelect'
import Input from '../ui/Input'
import Select from '../ui/Select'
import ModalForm from './ModalForm'
import { toInputValue, toNumberOrNull } from './numeric'
import './domain.css'

const TYPES = [
  { value: 'REAL_ESTATE', label: 'Real estate' },
  { value: 'VEHICLE', label: 'Vehicle' },
  { value: 'JEWELRY', label: 'Jewelry' },
  { value: 'GOLD', label: 'Gold bullion' },
  { value: 'OTHER', label: 'Other' },
]

const BLANK = {
  name: '',
  type: 'REAL_ESTATE',
  acquisitionCost: '',
  currentValue: '',
  currency: 'INR',
}

function seed(initial) {
  return {
    name: initial?.name ?? '',
    type: initial?.type || 'REAL_ESTATE',
    acquisitionCost: toInputValue(initial?.acquisitionCost),
    currentValue: toInputValue(initial?.currentValue),
    currency: initial?.currency || 'INR',
  }
}

/**
 * AssetFormModal — physical asset create/edit (design.md §9.2/§11.5).
 * The parent owns the API call via `onSubmit(payload)`.
 */
export default function AssetFormModal({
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

    const acquisition = toNumberOrNull(form.acquisitionCost)
    if (acquisition != null && acquisition < 0) {
      next.acquisitionCost = 'Acquisition cost cannot be negative.'
    }

    const current = toNumberOrNull(form.currentValue)
    if (current == null || current < 0) next.currentValue = 'Enter the current value.'

    setErrors(next)
    return Object.keys(next).length === 0
  }

  const handleSubmit = event => {
    event.preventDefault()
    if (!validate()) return

    onSubmit({
      name: form.name.trim(),
      type: form.type,
      acquisitionCost: toNumberOrNull(form.acquisitionCost) ?? 0,
      currentValue: toNumberOrNull(form.currentValue),
      currency: form.currency,
    })
  }

  const prefix = form.currency === 'INR' ? '₹' : undefined
  const suffix = form.currency === 'INR' ? undefined : form.currency

  return (
    <ModalForm
      open={open}
      title={initial ? 'Edit asset' : 'Add asset'}
      submitLabel={initial ? 'Save changes' : 'Add asset'}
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
            placeholder="e.g. Ganga Kalash Flat"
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

        <CurrencySelect
          value={form.currency}
          onChange={currency => updateField('currency', currency)}
        />

        <Input
          label="Acquisition cost"
          type="number"
          min="0"
          step="0.01"
          inputMode="decimal"
          prefix={prefix}
          suffix={suffix}
          value={form.acquisitionCost}
          onChange={event => updateField('acquisitionCost', event.target.value)}
          error={errors.acquisitionCost}
          help="Leave blank when unknown."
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
      </div>
    </ModalForm>
  )
}
