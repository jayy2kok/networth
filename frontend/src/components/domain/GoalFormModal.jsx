import { useEffect, useId, useState } from 'react'
import CurrencySelect from '../ui/CurrencySelect'
import DatePicker from '../ui/DatePicker'
import Field from '../ui/Field'
import Input from '../ui/Input'
import Select from '../ui/Select'
import ModalForm from './ModalForm'
import { toInputValue, toNumberOrNull } from './numeric'
import { GOAL_CATEGORIES } from '../../utils/goalLabels'
import './domain.css'

const BLANK = {
  name: '',
  category: 'CUSTOM',
  targetAmount: '',
  currency: 'INR',
  currentValue: '',
  targetDate: '',
  notes: '',
}

function seed(initial) {
  return {
    name: initial?.name ?? '',
    category: initial?.category || 'CUSTOM',
    targetAmount: toInputValue(initial?.targetAmount),
    currency: initial?.currency || 'INR',
    currentValue: toInputValue(initial?.currentValue),
    targetDate: initial?.targetDate ?? '',
    notes: initial?.notes ?? '',
  }
}

/** Local today in YYYY-MM-DD; targetDate must be strictly future (backend: isAfter). */
function todayISO() {
  const now = new Date()
  const year = now.getFullYear()
  const month = String(now.getMonth() + 1).padStart(2, '0')
  const day = String(now.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

/** Local tomorrow in YYYY-MM-DD — the earliest selectable target date. */
function tomorrowISO() {
  const now = new Date()
  const tomorrow = new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1)
  const year = tomorrow.getFullYear()
  const month = String(tomorrow.getMonth() + 1).padStart(2, '0')
  const day = String(tomorrow.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

/**
 * GoalFormModal — savings-goal create/edit (Issue #34). The parent owns the API
 * call via `onSubmit(payload)`; `initial` is the GoalEntry from the profile, so
 * `notes` survives editing (the dashboard summary items carry no notes).
 */
export default function GoalFormModal({
  open,
  initial,
  onClose,
  onSubmit,
  submitting = false,
  error,
}) {
  const [form, setForm] = useState(BLANK)
  const [errors, setErrors] = useState({})
  const notesId = useId()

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
    const name = form.name.trim()
    if (!name) next.name = 'Enter a name.'
    else if (name.length > 80) next.name = 'Name must be at most 80 characters.'

    const target = toNumberOrNull(form.targetAmount)
    if (target == null || target <= 0)
      next.targetAmount = 'Enter a target amount greater than zero.'

    const current = toNumberOrNull(form.currentValue)
    if (current != null && current < 0) next.currentValue = 'Current value cannot be negative.'

    if (!form.targetDate) next.targetDate = 'Pick a target date.'
    else if (form.targetDate <= todayISO()) next.targetDate = 'Target date must be in the future.'

    const notes = form.notes.trim()
    if (notes.length > 500) next.notes = 'Notes must be at most 500 characters.'

    setErrors(next)
    return Object.keys(next).length === 0
  }

  const handleSubmit = event => {
    event.preventDefault()
    if (!validate()) return

    onSubmit({
      name: form.name.trim(),
      category: form.category,
      targetAmount: toNumberOrNull(form.targetAmount),
      currency: form.currency,
      currentValue: toNumberOrNull(form.currentValue) ?? 0,
      targetDate: form.targetDate,
      notes: form.notes.trim() || undefined,
    })
  }

  const prefix = form.currency === 'INR' ? '₹' : undefined
  const suffix = form.currency === 'INR' ? undefined : form.currency

  return (
    <ModalForm
      open={open}
      title={initial ? 'Edit goal' : 'Add goal'}
      submitLabel={initial ? 'Save changes' : 'Add goal'}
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
            maxLength={80}
            value={form.name}
            onChange={event => updateField('name', event.target.value)}
            error={errors.name}
            placeholder="e.g. Emergency Reserve Fund"
            autoComplete="off"
          />
        </div>

        <Select
          label="Category"
          required
          options={GOAL_CATEGORIES}
          value={form.category}
          onChange={event => updateField('category', event.target.value)}
        />

        <CurrencySelect
          value={form.currency}
          onChange={currency => updateField('currency', currency)}
        />

        <Input
          label="Target amount"
          type="number"
          min="0"
          step="0.01"
          inputMode="decimal"
          required
          prefix={prefix}
          suffix={suffix}
          value={form.targetAmount}
          onChange={event => updateField('targetAmount', event.target.value)}
          error={errors.targetAmount}
        />

        <Input
          label="Current value"
          type="number"
          min="0"
          step="0.01"
          inputMode="decimal"
          prefix={prefix}
          suffix={suffix}
          value={form.currentValue}
          onChange={event => updateField('currentValue', event.target.value)}
          error={errors.currentValue}
          help="Amount already saved towards this goal. Leave blank to start at zero."
        />

        <div className="domain-form__full">
          <DatePicker
            label="Target date"
            required
            min={tomorrowISO()}
            value={form.targetDate}
            onChange={event => updateField('targetDate', event.target.value)}
            error={errors.targetDate}
            help="The date you plan to reach this goal. Must be in the future."
          />
        </div>

        <div className="domain-form__full">
          <Field
            htmlFor={notesId}
            label="Notes"
            error={errors.notes}
            help="Optional — up to 500 characters."
          >
            <textarea
              id={notesId}
              className="field__input goal-form__notes"
              value={form.notes}
              onChange={event => updateField('notes', event.target.value)}
              maxLength={500}
              rows={3}
              aria-invalid={errors.notes ? 'true' : undefined}
            />
          </Field>
        </div>
      </div>
    </ModalForm>
  )
}
