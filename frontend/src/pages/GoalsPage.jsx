import { useState } from 'react'
import {
  Badge,
  Button,
  ConfirmDialog,
  DeleteIconButton,
  EditIconButton,
  EmptyState,
  ErrorState,
  GoalFormModal,
  MetricCard,
  Skeleton,
  Switch,
  useToast,
} from '../components'
import { useDashboard } from '../hooks/useDashboard'
import { useProfile } from '../hooks/useProfile'
import * as profileApi from '../services/profile'
import {
  goalCategoryLabel,
  goalCategoryVariant,
  goalFundingModeLabel,
  goalStatusLabel,
  goalStatusVariant,
} from '../utils/goalLabels'
import { formatCurrency, formatINR } from '../utils/formatCurrency'
import './GoalsPage.css'

const MONTH_NAMES = [
  'Jan',
  'Feb',
  'Mar',
  'Apr',
  'May',
  'Jun',
  'Jul',
  'Aug',
  'Sep',
  'Oct',
  'Nov',
  'Dec',
]

/** "2026-12-20" → "20 Dec 2026"; "2026-12" → "Dec 2026"; locale-stable (design.md §4). */
function formatGoalDate(value) {
  if (!value) return '—'
  const [year, month, day] = String(value).split('-')
  const monthName = MONTH_NAMES[Number(month) - 1]
  if (!monthName || !year) return value
  return day ? `${Number(day)} ${monthName} ${year}` : `${monthName} ${year}`
}

/** "2031-03" → "Mar 2031" for the projected-completion month. */
function formatGoalMonth(value) {
  return formatGoalDate(`${value}-01`).replace(/^\d+ /, '')
}

function monthlyContributionText(item) {
  const value = item.requiredMonthlyContribution
  if (value == null) return { text: 'Target date passed', tone: 'muted' }
  if (value === 0) return { text: 'No extra monthly saving needed', tone: 'positive' }
  return { text: `${formatINR(value)}/mo needed`, tone: 'muted' }
}

/** "62.5" → "62.5%"; "60" → "60%" — up to 1 decimal, no trailing zeros. */
function formatPct(value) {
  return `${Number(Number(value).toFixed(1))}%`
}

function projectedText(item) {
  if (item.status === 'COMPLETED') return { text: 'Completed', tone: 'positive' }
  if (item.projectedCompletion) {
    return { text: formatGoalMonth(item.projectedCompletion), tone: 'muted' }
  }
  return { text: 'Unreachable without contributions', tone: 'warning' }
}

/** One resolved allocation slice on a goal card: pinned vs auto-assigned. */
function AllocationChip({ allocation }) {
  const isAuto = allocation.allocationMode === 'AUTO'
  return (
    <li className={`goal-card__allocation goal-card__allocation--${isAuto ? 'auto' : 'manual'}`}>
      <span className="goal-card__allocation-title">
        <span className="goal-card__allocation-dot" aria-hidden="true" />
        {allocation.name}
      </span>
      <span className="goal-card__allocation-meta">
        {formatINR(allocation.allocatedAmountInr)} · {formatPct(allocation.allocationPct ?? 0)}
      </span>
    </li>
  )
}

const ALLOCATION_PREVIEW_LIMIT = 4

/** Allocation breakdown on a goal card — top 4, expandable when there are more. */
function AllocationsBreakdown({ allocations }) {
  const [expanded, setExpanded] = useState(false)
  const canCollapse = allocations.length > ALLOCATION_PREVIEW_LIMIT
  const visible =
    canCollapse && !expanded ? allocations.slice(0, ALLOCATION_PREVIEW_LIMIT) : allocations
  const hidden = allocations.length - visible.length

  return (
    <div className="goal-card__allocations">
      <span className="goal-card__allocations-title">Allocations</span>
      <ul className="goal-card__allocations-list">
        {visible.map(allocation => (
          <AllocationChip
            key={`${allocation.assetType}:${allocation.assetId}`}
            allocation={allocation}
          />
        ))}
      </ul>
      {canCollapse ? (
        <button
          type="button"
          className="goal-card__allocations-more"
          onClick={() => setExpanded(current => !current)}
          aria-expanded={expanded}
        >
          {expanded ? 'Show fewer' : `+${hidden} more`}
        </button>
      ) : null}
    </div>
  )
}

function GoalCard({ item, notes, onEdit, onDelete }) {
  const fundedPct = item.fundedPct ?? 0
  const fillTone = item.status === 'BEHIND' ? 'warning' : 'positive'
  const monthsLeft = item.monthsRemaining ?? 0
  const hasNativeCurrency = Boolean(item.currency) && String(item.currency).toUpperCase() !== 'INR'
  const monthly = monthlyContributionText(item)
  const projected = projectedText(item)
  // effectiveCurrentInr is the corpus behind fundedPct — manual + auto when
  // allocator is active, the tracked current value otherwise. Use it for the
  // saved figure so the number always agrees with the progress bar.
  const savedInr = item.effectiveCurrentInr ?? item.currentValueInr ?? item.currentValue ?? 0
  const { fundingMode } = item

  return (
    <article className="goal-card">
      <header className="goal-card__head">
        <Badge variant={goalCategoryVariant(item.category)}>
          {goalCategoryLabel(item.category)}
        </Badge>
        <div className="goal-card__actions">
          <EditIconButton label={`Edit ${item.name}`} onClick={onEdit} />
          <DeleteIconButton label={`Delete ${item.name}`} onClick={onDelete} />
        </div>
      </header>

      <h3 className="goal-card__name">{item.name}</h3>

      <div className="goal-card__meta">
        <Badge variant={goalStatusVariant(item.status)}>{goalStatusLabel(item.status)}</Badge>
        {fundingMode ? (
          <span
            className={`goal-card__funding goal-card__funding--${String(fundingMode)
              .toLowerCase()
              .replaceAll('_', '-')}`}
          >
            <span className="goal-card__funding-dot" aria-hidden="true" />
            {goalFundingModeLabel(fundingMode)}
          </span>
        ) : null}
        <span className="goal-card__date">
          Target {formatGoalDate(item.targetDate)}
          {monthsLeft > 0 ? (
            <span className="goal-card__months">
              {' '}
              · {monthsLeft} {monthsLeft === 1 ? 'month' : 'months'} left
            </span>
          ) : monthsLeft === 0 &&
            item.requiredMonthlyContribution != null &&
            item.status !== 'COMPLETED' ? (
            <span className="goal-card__months"> · &lt; 1 month left</span>
          ) : null}
        </span>
      </div>

      <div
        className="goal-card__progress"
        role="progressbar"
        aria-valuemin="0"
        aria-valuemax="100"
        aria-valuenow={fundedPct}
        aria-label={`${item.name} is ${fundedPct}% funded`}
      >
        <span className="goal-card__progress-track" aria-hidden="true">
          <span
            className={`goal-card__progress-fill goal-card__progress-fill--${fillTone}`}
            style={{ width: `${fundedPct}%` }}
          />
        </span>
        <span className="goal-card__progress-value">{fundedPct.toFixed(1)}%</span>
      </div>

      <div className="goal-card__amounts">
        <span className="goal-card__amount">
          {formatINR(savedInr)} <small>saved</small>
        </span>
        <span className="goal-card__amount goal-card__amount--target">
          of {formatINR(item.targetAmountInr)}
        </span>
      </div>

      {hasNativeCurrency ? (
        <div className="goal-card__native">
          {formatCurrency(item.targetAmount, item.currency)} target ·{' '}
          {formatCurrency(item.currentValue, item.currency)} saved
        </div>
      ) : null}

      {item.allocations?.length > 0 ? (
        <AllocationsBreakdown allocations={item.allocations} />
      ) : null}

      <dl className="goal-card__stats">
        <div className="goal-card__stat">
          <dt>Monthly needed</dt>
          <dd className={`goal-card__stat-value goal-tone-${monthly.tone}`}>{monthly.text}</dd>
        </div>
        <div className="goal-card__stat">
          <dt>Projected completion</dt>
          <dd className={`goal-card__stat-value goal-tone-${projected.tone}`}>{projected.text}</dd>
        </div>
      </dl>

      {notes ? <p className="goal-card__notes">{notes}</p> : null}
    </article>
  )
}

/**
 * /goals (Issue #34, GOAL-7) — savings-goal CRUD with per-goal progress,
 * monthly-need and projected-completion figures. The dashboard summary owns the
 * computed items; the profile owns the persisted entries (notes).
 */
export default function GoalsPage() {
  const {
    profile,
    loading: profileLoading,
    error: profileError,
    reload: reloadProfile,
  } = useProfile()
  const {
    summary,
    loading: summaryLoading,
    error: summaryError,
    reload: reloadDashboard,
  } = useDashboard()
  const { toast } = useToast()

  const [formOpen, setFormOpen] = useState(false)
  const [editing, setEditing] = useState(null)
  const [saving, setSaving] = useState(false)
  const [saveError, setSaveError] = useState(null)
  const [confirming, setConfirming] = useState(null)
  const [deleting, setDeleting] = useState(false)
  const [autoAssignBusy, setAutoAssignBusy] = useState(false)

  const goalsSummary = summary?.goalsSummary
  const items = goalsSummary?.items || []
  const total = goalsSummary?.total ?? items.length
  const onTrack = goalsSummary?.onTrack ?? 0
  const behind = goalsSummary?.behind ?? 0
  const completed = goalsSummary?.completed ?? 0
  const totalTargetInr = goalsSummary?.totalTargetInr ?? 0
  const totalCurrentInr = goalsSummary?.totalCurrentInr ?? 0
  const autoAssignGoals = Boolean(goalsSummary?.autoAssignGoals)
  const totalMonthlyRequired = items.reduce(
    (sum, item) => sum + (item.requiredMonthlyContribution ?? 0),
    0,
  )

  const loading = (profileLoading && !profile) || (summaryLoading && !summary)
  const loadError =
    (!profile && profileError) || (!summary && summaryError) ? summaryError || profileError : null
  const aggregatePct =
    totalTargetInr > 0 ? Math.min(100, (totalCurrentInr / totalTargetInr) * 100) : 0

  const reloadAll = () => {
    reloadProfile()
    reloadDashboard()
  }

  /**
   * Flips the profile-level auto-assign toggle; the shared stores refetch via
   * `updateGoalSettings`, so the switch and the unallocated figure settle from
   * fresh data rather than optimistic local state.
   */
  const handleAutoAssignToggle = async next => {
    setAutoAssignBusy(true)
    try {
      await profileApi.updateGoalSettings(next)
      toast(next ? 'Auto-assign turned on' : 'Auto-assign turned off', 'success')
    } catch (toggleError) {
      toast(
        toggleError.response?.data?.error || 'Could not update auto-assign. Please try again.',
        'error',
      )
    } finally {
      setAutoAssignBusy(false)
    }
  }

  const openAdd = () => {
    setEditing(null)
    setSaveError(null)
    setFormOpen(true)
  }

  const openEdit = item => {
    // The summary item has the computed metrics but no notes; prefer the
    // persisted profile entry so notes survive editing.
    const entry = profile?.goals?.find(goal => goal.id === item.id)
    setEditing(entry || item)
    setSaveError(null)
    setFormOpen(true)
  }

  const closeForm = () => {
    setFormOpen(false)
    setEditing(null)
  }

  const save = async payload => {
    setSaving(true)
    setSaveError(null)
    try {
      if (editing) await profileApi.updateGoal(editing.id, payload)
      else await profileApi.addGoal(payload)
      toast(editing ? 'Goal updated' : 'Goal added', 'success')
      closeForm()
    } catch (error) {
      setSaveError(error.response?.data?.error || 'Could not save this goal. Please try again.')
    } finally {
      setSaving(false)
    }
  }

  const confirmDelete = async () => {
    if (!confirming) return
    setDeleting(true)
    try {
      await profileApi.deleteGoal(confirming.id)
      toast('Goal deleted', 'success')
      setConfirming(null)
    } catch (error) {
      toast(error.response?.data?.error || 'Could not delete this goal.', 'error')
    } finally {
      setDeleting(false)
    }
  }

  if (loading) {
    return (
      <div className="goals-kpis" aria-busy="true" aria-live="polite">
        <Skeleton variant="card" />
        <Skeleton variant="card" />
        <Skeleton variant="card" />
        <Skeleton variant="card" />
        <Skeleton variant="card" />
      </div>
    )
  }

  if (loadError) {
    return (
      <ErrorState
        title="Goals unavailable"
        message="We could not load your savings goals. Please try again."
        onRetry={reloadAll}
      />
    )
  }

  return (
    <>
      <header className="goals-header">
        <div>
          <h1 className="page-title">Goals</h1>
          <p className="page-meta">
            {total} {total === 1 ? 'goal' : 'goals'} tracked · amounts in INR
          </p>
        </div>
        <div className="goals-header-actions">
          <Button onClick={openAdd}>Add goal</Button>
        </div>
      </header>

      <div className="goals-controls">
        <div className="goals-controls__auto">
          <Switch
            id="goals-auto-assign"
            checked={autoAssignGoals}
            onChange={handleAutoAssignToggle}
            disabled={autoAssignBusy}
            label="Auto-assign by maturity"
          />
          {autoAssignBusy ? (
            <span className="goals-controls__busy" role="status">
              Saving…
            </span>
          ) : null}
        </div>
        <p className="goals-controls__description">
          {autoAssignGoals
            ? 'Goals are auto-funded from spare investments — nearest target dates first, liquid holdings before illiquid.'
            : 'Goals are funded only by linked assets and the amounts you enter.'}
        </p>
        {autoAssignGoals ? (
          <div className="goals-controls__unallocated" role="status">
            <span className="goals-controls__unallocated-label">Unallocated investments</span>
            <span className="goals-controls__unallocated-value">
              {formatINR(goalsSummary?.unallocatedInvestmentsInr)}
            </span>
          </div>
        ) : null}
      </div>

      <div className="goals-kpis">
        <MetricCard
          label="Total goals"
          value={total}
          deltaText={`${completed} completed`}
          hint="Savings goals you are tracking towards their target corpus."
        />
        <MetricCard
          label="Overall progress"
          value={`${aggregatePct.toFixed(1)}%`}
          deltaText={`${formatINR(totalCurrentInr)} saved of ${formatINR(totalTargetInr)}`}
          hint="Combined current value across all goals divided by combined targets, in INR."
        />
        <MetricCard
          label="On track"
          value={onTrack}
          deltaText="On schedule"
          deltaTone={onTrack > 0 ? 'positive' : 'neutral'}
        />
        <MetricCard
          label="Behind"
          value={behind}
          deltaText="Needs attention"
          deltaTone={behind > 0 ? 'negative' : 'neutral'}
        />
        <MetricCard
          label="Monthly needed"
          value={formatINR(totalMonthlyRequired)}
          deltaText="To reach every target"
          hint="Sum of the monthly contribution each goal needs to be funded by its target date."
        />
      </div>

      {items.length === 0 ? (
        <div className="card">
          <EmptyState
            icon="◎"
            title="No goals yet"
            description="Set a savings target — an emergency reserve, a home, retirement — and track progress towards it."
            action={<Button onClick={openAdd}>Create goal</Button>}
          />
        </div>
      ) : (
        <div className="goals-grid">
          {items.map(item => {
            const profileEntry = profile?.goals?.find(goal => goal.id === item.id)
            return (
              <GoalCard
                key={item.id}
                item={item}
                notes={profileEntry?.notes}
                onEdit={() => openEdit(item)}
                onDelete={() => setConfirming(item)}
              />
            )
          })}
        </div>
      )}

      <GoalFormModal
        open={formOpen}
        initial={editing}
        onClose={closeForm}
        onSubmit={save}
        submitting={saving}
        error={saveError}
        profile={profile}
        autoAssignGoals={autoAssignGoals}
      />

      <ConfirmDialog
        open={Boolean(confirming)}
        title={`Delete ${confirming?.name ?? 'this goal'}?`}
        message="This removes the goal from your profile permanently. Progress cannot be recovered."
        confirmLabel="Delete"
        destructive
        busy={deleting}
        onConfirm={confirmDelete}
        onCancel={() => setConfirming(null)}
      />
    </>
  )
}
