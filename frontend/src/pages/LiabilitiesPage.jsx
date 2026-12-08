import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import {
  MetricCard,
  LiabilityFormModal,
  Table,
  SegmentedControl,
  Badge,
  ConfirmDialog,
  EmptyState,
  ErrorState,
  Skeleton,
  Button,
  Tooltip,
  useToast,
} from '../components'
import { useProfile } from '../hooks/useProfile'
import * as profileApi from '../services/profile'
import { formatINR } from '../utils/formatCurrency'
import useIsMobile from '../hooks/useIsMobile'
import MobileAccordionRow from '../components/common/MobileAccordionRow'
import { invalidateFinancialData } from '../hooks/useSharedFinancialData'
import { ActionMenu } from './BudgetPage'
import './LiabilitiesPage.css'

const TABS = [
  { value: 'assets', label: 'Assets' },
  { value: 'liabilities', label: 'Liabilities' },
]

function typeBadge(type) {
  const tones = {
    HOME_LOAN: 'home-loan',
    PERSONAL_LOAN: 'need',
    CAR_LOAN: 'want',
    EDUCATION_LOAN: 'info',
    OTHER: 'default',
  }
  return tones[type] || 'default'
}

function liabilityTypeLabel(type) {
  return (type || 'OTHER').replace(/_/g, ' ')
}

/** Locale-stable "12 Oct 2024" for first-EMI dates (design.md §4). */
function formatDay(value) {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return '—'
  return new Intl.DateTimeFormat('en-IN', {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  }).format(date)
}

/**
 * /liabilities (design.md §11.5) — loans: summary KPIs, full DATA-3 table and
 * the add/edit modal. Liabilities are the source of truth for EMIs; Budget
 * shows the derived EMI read-only, so this page owns no separate EMI expense.
 */
export default function LiabilitiesPage() {
  const navigate = useNavigate()
  const isMobile = useIsMobile()
  const { profile, loading, error, reload } = useProfile()
  const { toast } = useToast()

  const [formOpen, setFormOpen] = useState(false)
  const [editing, setEditing] = useState(null)
  const [saving, setSaving] = useState(false)
  const [saveError, setSaveError] = useState(null)
  const [deleting, setDeleting] = useState(null)
  const [deleteBusy, setDeleteBusy] = useState(false)

  const list = profile?.liabilities || []

  const totalOutstanding = list.reduce(
    (sum, liability) => sum + (liability.outstandingAmount ?? 0),
    0,
  )
  const totalEmi = list.reduce((sum, liability) => sum + (liability.emi ?? 0), 0)

  /* Weighted average ROI — outstanding amounts are the weights, so a large
   * home loan at 7% dominates a small personal loan at 14%. */
  const weightedRoi =
    totalOutstanding > 0
      ? list.reduce(
          (sum, liability) => sum + (liability.roi ?? 0) * (liability.outstandingAmount ?? 0),
          0,
        ) / totalOutstanding
      : null

  const openAdd = () => {
    setEditing(null)
    setSaveError(null)
    setFormOpen(true)
  }

  const openEdit = liability => {
    setEditing(liability)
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
      if (editing) await profileApi.updateLiability(editing.id, payload)
      else await profileApi.addLiability(payload)
      await reload()
      invalidateFinancialData()
      toast(editing ? 'Liability updated' : 'Liability added', 'success')
      closeForm()
    } catch (e) {
      setSaveError(e.response?.data?.error || 'Save failed. Please try again.')
    } finally {
      setSaving(false)
    }
  }

  const confirmDelete = async () => {
    if (!deleting) return
    setDeleteBusy(true)
    try {
      await profileApi.deleteLiability(deleting.id)
      await reload()
      invalidateFinancialData()
      toast('Liability deleted', 'success')
      setDeleting(null)
    } catch {
      toast('Could not delete this liability', 'error')
      // Keep the dialog open so the person can retry or cancel.
    } finally {
      setDeleteBusy(false)
    }
  }

  const columns = [
    {
      key: 'name',
      header: 'Name',
      render: liability => (
        <>
          <span style={{ fontWeight: 600 }}>{liability.name}</span>
          <Badge className="liabilities-type-badge" variant={typeBadge(liability.type)}>
            {liabilityTypeLabel(liability.type)}
          </Badge>
        </>
      ),
    },
    {
      key: 'outstanding',
      header: 'Outstanding',
      align: 'right',
      render: liability => (
        <span className="text-loss">{formatINR(liability.outstandingAmount)}</span>
      ),
    },
    {
      key: 'emi',
      header: 'EMI / month',
      align: 'right',
      render: liability => (liability.emi ? formatINR(liability.emi) : '—'),
    },
    {
      key: 'roi',
      header: 'ROI',
      align: 'right',
      render: liability => (liability.roi != null ? `${liability.roi}%` : '—'),
    },
    {
      key: 'loanType',
      header: 'Loan type',
      render: liability => <Badge variant="default">{liability.loanType || 'REGULAR'}</Badge>,
    },
    {
      key: 'firstEmiDate',
      header: 'First EMI',
      render: liability => formatDay(liability.firstEmiDate),
    },
    {
      key: 'remainingEmis',
      header: 'Remaining EMIs',
      align: 'right',
      render: liability => liability.remainingEmis ?? '—',
    },
    {
      key: 'tenureYears',
      header: 'Tenure',
      align: 'right',
      render: liability => (liability.tenureYears != null ? `${liability.tenureYears} yrs` : '—'),
    },
    {
      key: 'actions',
      header: '',
      align: 'right',
      render: liability => (
        <div className="actions-cell">
          <ActionMenu
            triggerText="⋯"
            triggerAriaLabel={`Actions for ${liability.name}`}
            triggerClassName="btn btn-secondary btn-sm budget-row-menu__trigger"
            menuLabel={`Actions for ${liability.name}`}
            items={[
              { label: 'Edit', onSelect: () => openEdit(liability) },
              { label: 'Delete', danger: true, onSelect: () => setDeleting(liability) },
            ]}
          />
        </div>
      ),
    },
  ]

  if (loading) {
    return (
      <div className="liabilities-kpis" aria-busy="true" aria-live="polite">
        <Skeleton variant="card" />
        <Skeleton variant="card" />
        <Skeleton variant="card" />
        <Skeleton variant="card" />
      </div>
    )
  }

  if (error) {
    return <ErrorState onRetry={reload} />
  }

  return (
    <>
      <header className="liabilities-header">
        <div>
          <h1 className="page-title">Liabilities</h1>
          <p className="page-meta">
            {list.length} {list.length === 1 ? 'loan' : 'loans'} tracked
          </p>
        </div>
        <div className="liabilities-header-actions">
          <SegmentedControl
            options={TABS}
            value="liabilities"
            onChange={value => navigate(value === 'assets' ? '/assets' : '/liabilities')}
            ariaLabel="Switch between assets and liabilities"
          />
          <Button onClick={openAdd}>Add liability</Button>
        </div>
      </header>

      <div className="liabilities-kpis">
        <MetricCard
          label="Total outstanding"
          value={formatINR(totalOutstanding)}
          hint="Outstanding balance across every tracked loan."
        />
        <MetricCard
          label="Monthly EMI"
          value={formatINR(totalEmi)}
          hint="Sum of every liability's monthly EMI."
        />
        <MetricCard
          label="Weighted ROI"
          value={weightedRoi != null ? `${weightedRoi.toFixed(2)}%` : '—'}
          hint="Average interest rate weighted by each loan's outstanding amount."
        />
        <MetricCard label="Loans" value={list.length} />
      </div>

      <p className="emi-note">
        <span>
          <strong>Liabilities are the source of truth for EMIs.</strong> Budget shows the derived
          monthly EMI as a read-only line, so there is no separate editable EMI expense to keep in
          sync.
        </span>
        <Tooltip
          label="About the EMI relationship"
          text="Every loan's EMI is stored on the liability itself. The budget screen adds these up and shows the total as a read-only derived line, which avoids counting the same outflow twice."
        />
      </p>

      {isMobile ? (
        <div className="accordion-list">
          {list.map(liability => (
            <MobileAccordionRow
              key={liability.id}
              summaryLeft={
                <>
                  <span style={{ fontWeight: 600 }}>{liability.name}</span>
                  <Badge variant={typeBadge(liability.type)}>
                    {liabilityTypeLabel(liability.type)}
                  </Badge>
                </>
              }
              summaryRight={
                <span className="text-loss">{formatINR(liability.outstandingAmount)}</span>
              }
              actions={
                <ActionMenu
                  triggerText="⋯"
                  triggerAriaLabel={`Actions for ${liability.name}`}
                  triggerClassName="btn btn-secondary btn-sm budget-row-menu__trigger"
                  menuLabel={`Actions for ${liability.name}`}
                  items={[
                    { label: 'Edit', onSelect: () => openEdit(liability) },
                    { label: 'Delete', danger: true, onSelect: () => setDeleting(liability) },
                  ]}
                />
              }
            >
              <span className="accordion-detail-label">Outstanding</span>
              <span className="text-loss">{formatINR(liability.outstandingAmount)}</span>

              <span className="accordion-detail-label">EMI / month</span>
              <span>{liability.emi ? formatINR(liability.emi) : '—'}</span>

              <span className="accordion-detail-label">ROI</span>
              <span>{liability.roi != null ? `${liability.roi}%` : '—'}</span>

              <span className="accordion-detail-label">Loan type</span>
              <Badge variant="default">{liability.loanType || 'REGULAR'}</Badge>

              <span className="accordion-detail-label">First EMI date</span>
              <span>{formatDay(liability.firstEmiDate)}</span>

              <span className="accordion-detail-label">Remaining EMIs</span>
              <span>{liability.remainingEmis ?? '—'}</span>

              <span className="accordion-detail-label">Tenure</span>
              <span>{liability.tenureYears != null ? `${liability.tenureYears} yrs` : '—'}</span>
            </MobileAccordionRow>
          ))}
        </div>
      ) : (
        <Table
          columns={columns}
          rows={list}
          className="liabilities-table"
          empty={
            <EmptyState
              icon="💳"
              title="No liabilities"
              description="Add home, car, personal, and education loans to track what you owe."
              action={<Button onClick={openAdd}>Add liability</Button>}
            />
          }
        />
      )}

      <LiabilityFormModal
        open={formOpen}
        initial={editing}
        onClose={closeForm}
        onSubmit={save}
        submitting={saving}
        error={saveError}
      />

      <ConfirmDialog
        open={Boolean(deleting)}
        title={`Delete ${deleting?.name ?? 'loan'}?`}
        message="This removes the loan from your profile permanently. The monthly EMI total updates immediately."
        confirmLabel="Delete"
        destructive
        busy={deleteBusy}
        onConfirm={confirmDelete}
        onCancel={() => setDeleting(null)}
      />
    </>
  )
}
