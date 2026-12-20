import { useEffect, useId, useMemo, useState } from 'react'
import Button from '../ui/Button'
import CurrencySelect from '../ui/CurrencySelect'
import DatePicker from '../ui/DatePicker'
import Field from '../ui/Field'
import Input from '../ui/Input'
import Select from '../ui/Select'
import ModalForm from './ModalForm'
import { toInputValue, toNumberOrNull } from './numeric'
import { GOAL_CATEGORIES } from '../../utils/goalLabels'
import { formatINR } from '../../utils/formatCurrency'
import './domain.css'

const BLANK = {
  name: '',
  category: 'CUSTOM',
  targetAmount: '',
  currency: 'INR',
  currentValue: '',
  targetDate: '',
  notes: '',
  allocations: [],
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
    allocations: (initial?.allocations ?? []).map(allocation => ({
      assetType: allocation.assetType,
      assetId: allocation.assetId,
      allocationPct: toInputValue(allocation.allocationPct),
    })),
  }
}

function allocationKey(assetType, assetId) {
  return `${assetType}:${assetId}`
}

/** "62.5" → "62.5%"; "60" → "60%" — no trailing zeros. */
function formatPct(value) {
  return `${Number(Number(value).toFixed(1))}%`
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
 * Every investment/asset the owner can pin to this goal, with its current INR
 * value and the percentage still free ({@code 100 - usedByOtherGoalsPct}).
 * Holdings with no free percentage are hidden unless the goal being edited
 * already links them, so an existing link stays adjustable.
 */
function resolveAssetOptions(profile, editingId, currentAllocations) {
  const usedPctByKey = new Map()
  const otherGoals = (profile?.goals ?? []).filter(goal => !goal.id || goal.id !== editingId)
  otherGoals.forEach(goal => {
    const allocations = goal.allocations ?? []
    allocations.forEach(allocation => {
      const key = allocationKey(allocation.assetType, allocation.assetId)
      usedPctByKey.set(key, (usedPctByKey.get(key) || 0) + (Number(allocation.allocationPct) || 0))
    })
  })
  const linkedKeys = new Set(
    (currentAllocations ?? []).map(allocation =>
      allocationKey(allocation.assetType, allocation.assetId),
    ),
  )

  const options = []
  const collect = (assetType, entry) => {
    if (!entry?.id) return
    const key = allocationKey(assetType, entry.id)
    const usedPct = Math.min(100, usedPctByKey.get(key) || 0)
    const freePct = Math.max(0, 100 - usedPct)
    if (freePct <= 0 && !linkedKeys.has(key)) return
    options.push({
      key,
      assetType,
      assetId: entry.id,
      name: entry.name || 'Untitled holding',
      valueInr: Number(entry.currentValueINR ?? entry.currentValue ?? 0) || 0,
      freePct,
    })
  }
  const investments = profile?.investments ?? []
  investments.forEach(entry => collect('INVESTMENT', entry))
  const assets = profile?.assets ?? []
  assets.forEach(entry => collect('ASSET', entry))
  return options
}

/**
 * GoalFormModal — savings-goal create/edit (Issue #34, #37). The parent owns the API
 * call via `onSubmit(payload)`; `initial` is the GoalEntry from the profile, so
 * `notes` and `allocations[]` survive editing (the dashboard summary items carry
 * neither). When `profile` is provided, the "Linked assets" section lets the
 * owner pin holdings with a percentage of their current value.
 */
export default function GoalFormModal({
  open,
  initial,
  onClose,
  onSubmit,
  submitting = false,
  error,
  profile,
  autoAssignGoals = false,
}) {
  const [form, setForm] = useState(BLANK)
  const [errors, setErrors] = useState({})
  const [selectedKey, setSelectedKey] = useState('')
  const notesId = useId()

  useEffect(() => {
    if (!open) return
    setForm(seed(initial))
    setErrors({})
    setSelectedKey('')
  }, [open, initial])

  const editingId = initial?.id
  const assetOptions = useMemo(
    () => resolveAssetOptions(profile, editingId, form.allocations),
    [profile, editingId, form.allocations],
  )
  const optionByKey = useMemo(
    () => new Map(assetOptions.map(option => [option.key, option])),
    [assetOptions],
  )
  // Holdings already pinned to this goal — filtered out of the picker so the
  // same (assetType, assetId) can never be linked twice, but kept resolvable
  // in `optionByKey` so linked rows still show their name and free percentage.
  const linkedKeys = useMemo(
    () =>
      new Set(
        form.allocations.map(allocation => allocationKey(allocation.assetType, allocation.assetId)),
      ),
    [form.allocations],
  )
  const selectOptions = assetOptions
    .filter(option => !linkedKeys.has(option.key))
    .map(option => ({
      value: option.key,
      label: `${option.name} · ${formatINR(option.valueInr)} · ${formatPct(option.freePct)} free`,
    }))

  const updateField = (field, value) => {
    setForm(current => ({ ...current, [field]: value }))
    if (errors[field]) setErrors(current => ({ ...current, [field]: undefined }))
  }

  const addAllocation = () => {
    const option = optionByKey.get(selectedKey)
    if (!option) return
    // The picker already filters linked holdings, but guard anyway so the same
    // (assetType, assetId) can never be added twice.
    if (linkedKeys.has(selectedKey)) return
    setForm(current => ({
      ...current,
      allocations: [
        ...current.allocations,
        {
          assetType: option.assetType,
          assetId: option.assetId,
          // Default to the whole remaining free percentage; the estimate is
          // shown live and the pct field is editable.
          allocationPct: option.freePct > 0 ? toInputValue(option.freePct) : '',
        },
      ],
    }))
    if (errors.allocations) setErrors(current => ({ ...current, allocations: undefined }))
    setSelectedKey('')
  }

  const updateAllocationPct = (key, value) => {
    setForm(current => ({
      ...current,
      allocations: current.allocations.map(allocation =>
        allocationKey(allocation.assetType, allocation.assetId) === key
          ? { ...allocation, allocationPct: value }
          : allocation,
      ),
    }))
    // Clear the row's stale error as soon as the person starts correcting it.
    setErrors(current => {
      if (!current.allocations?.[key]) return current
      const allocations = { ...current.allocations }
      delete allocations[key]
      if (Object.keys(allocations).length === 0) return { ...current, allocations: undefined }
      return { ...current, allocations }
    })
  }

  const removeAllocation = key => {
    setForm(current => ({
      ...current,
      allocations: current.allocations.filter(
        allocation => allocationKey(allocation.assetType, allocation.assetId) !== key,
      ),
    }))
    // Clear the removed row's stale error so re-adding the holding starts clean.
    setErrors(current => {
      if (!current.allocations?.[key]) return current
      const allocations = { ...current.allocations }
      delete allocations[key]
      if (Object.keys(allocations).length === 0) return { ...current, allocations: undefined }
      return { ...current, allocations }
    })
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

    // Per-row pct errors keyed by "{assetType}:{assetId}" so rows stay stable.
    const allocationErrors = {}
    form.allocations.forEach(allocation => {
      const key = allocationKey(allocation.assetType, allocation.assetId)
      const option = optionByKey.get(key)
      const pct = toNumberOrNull(allocation.allocationPct)
      const maxPct = option ? option.freePct : 100
      if (pct == null || pct <= 0) {
        allocationErrors[key] = 'Enter a percentage greater than zero.'
      } else if (pct > maxPct + 1e-6) {
        allocationErrors[key] =
          `Cannot exceed ${formatPct(maxPct)} — the rest of this holding is pinned to other goals.`
      }
    })
    if (Object.keys(allocationErrors).length > 0) next.allocations = allocationErrors

    setErrors(next)
    return Object.keys(next).length === 0
  }

  const handleSubmit = event => {
    event.preventDefault()
    // The linked-assets section is optional; an empty allocation list is a
    // valid payload (it clears links on edit).
    if (!validate()) return

    onSubmit({
      name: form.name.trim(),
      category: form.category,
      targetAmount: toNumberOrNull(form.targetAmount),
      currency: form.currency,
      currentValue: toNumberOrNull(form.currentValue) ?? 0,
      targetDate: form.targetDate,
      notes: form.notes.trim() || undefined,
      allocations: form.allocations
        .map(allocation => ({
          assetType: allocation.assetType,
          assetId: allocation.assetId,
          allocationPct: toNumberOrNull(allocation.allocationPct),
        }))
        .filter(allocation => allocation.allocationPct != null),
    })
  }

  const prefix = form.currency === 'INR' ? '₹' : undefined
  const suffix = form.currency === 'INR' ? undefined : form.currency
  const hasLinkedSection = profile != null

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
          help="Used only when Auto-assign is OFF and no assets are linked."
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

        {hasLinkedSection ? (
          <div className="domain-form__full goal-form__linked">
            <span className="domain-form__section-title">
              Linked assets <span className="goal-form__optional">(optional)</span>
            </span>
            <p className="goal-form__linked-help">
              Pin an investment or asset to this goal with a percentage of its current value. Pinned
              holdings are applied before
              {autoAssignGoals ? ' auto-assign' : ' any other funding'}, so a holding is never
              double-counted.
            </p>

            {assetOptions.length === 0 ? (
              <p className="goal-form__linked-empty">
                No investments or assets available to link yet.
              </p>
            ) : selectOptions.length === 0 ? (
              <p className="goal-form__linked-empty">
                Every available holding is already linked to this goal.
              </p>
            ) : (
              <div className="goal-form__asset-add">
                <div className="goal-form__asset-add-select">
                  <Select
                    label="Holding to link"
                    placeholder="Choose a holding"
                    value={selectedKey}
                    onChange={event => setSelectedKey(event.target.value)}
                    options={selectOptions}
                  />
                </div>
                <Button
                  type="button"
                  variant="secondary"
                  onClick={addAllocation}
                  disabled={!selectedKey}
                  className="goal-form__asset-add-btn"
                >
                  Add link
                </Button>
              </div>
            )}

            {form.allocations.length > 0 ? (
              <ul className="goal-form__allocations">
                {form.allocations.map(allocation => {
                  const key = allocationKey(allocation.assetType, allocation.assetId)
                  const option = optionByKey.get(key)
                  const pct = toNumberOrNull(allocation.allocationPct)
                  const estimate = option && pct != null ? (option.valueInr * pct) / 100 : 0
                  const rowError = errors.allocations?.[key]
                  return (
                    <li className="goal-form__allocation" key={key}>
                      <div className="goal-form__allocation-info">
                        <span className="goal-form__allocation-name">
                          {option?.name ?? 'Linked holding'}
                        </span>
                        {option ? (
                          <span className="goal-form__allocation-meta">
                            {formatINR(option.valueInr)} · {formatPct(option.freePct)} free
                          </span>
                        ) : (
                          <span className="goal-form__allocation-meta">
                            This holding no longer exists in your profile.
                          </span>
                        )}
                      </div>
                      <div className="goal-form__allocation-controls">
                        <div className="goal-form__allocation-pct">
                          <label
                            className="goal-form__allocation-pct-label"
                            htmlFor={`goal-alloc-pct-${key}`}
                          >
                            % of holding
                          </label>
                          <div className="field__control">
                            <input
                              id={`goal-alloc-pct-${key}`}
                              className="field__input field__input--suffix"
                              type="number"
                              min="0"
                              max={option ? option.freePct : 100}
                              step="0.1"
                              inputMode="decimal"
                              value={allocation.allocationPct}
                              onChange={event => updateAllocationPct(key, event.target.value)}
                              aria-invalid={rowError ? 'true' : undefined}
                            />
                            <span className="field__suffix" aria-hidden="true">
                              %
                            </span>
                          </div>
                        </div>
                        <button
                          type="button"
                          className="goal-form__allocation-remove"
                          onClick={() => removeAllocation(key)}
                          aria-label={`Remove ${option?.name ?? 'linked holding'} from this goal`}
                        >
                          Remove
                        </button>
                      </div>
                      {rowError ? (
                        <span className="goal-form__allocation-error" role="alert">
                          {rowError}
                        </span>
                      ) : (
                        <span className="goal-form__allocation-estimate">
                          ≈ {formatINR(estimate)} into this goal
                        </span>
                      )}
                    </li>
                  )
                })}
              </ul>
            ) : null}
          </div>
        ) : null}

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
