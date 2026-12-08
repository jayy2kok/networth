import { useEffect, useMemo, useRef, useState } from 'react'
import {
  Badge,
  Button,
  ConfirmDialog,
  EmptyState,
  ErrorState,
  ExpenseFormModal,
  IncomeFormModal,
  MetricCard,
  SegmentedControl,
  Skeleton,
  Tooltip,
  useToast,
} from '../components'
import { useDashboard } from '../hooks/useDashboard'
import { useProfile } from '../hooks/useProfile'
import useIsMobile from '../hooks/useIsMobile'
import MobileAccordionRow from '../components/common/MobileAccordionRow'
import * as profileApi from '../services/profile'
import { formatINR } from '../utils/formatCurrency'
import './BudgetPage.css'

const PERIOD_OPTIONS = [
  { value: 'mo', label: 'Monthly' },
  { value: 'yr', label: 'Annual' },
]

const TAB_OPTIONS = [
  { value: 'expenses', label: 'Expenses' },
  { value: 'income', label: 'Income' },
]

const CATEGORY_LABELS = { NEED: 'Need', WANT: 'Want', SAVINGS: 'Savings / SIP' }
const CATEGORY_VARIANTS = { NEED: 'need', WANT: 'want', SAVINGS: 'savings' }

const FREQUENCY_LABELS = {
  MONTHLY: 'Monthly',
  QUARTERLY: 'Quarterly',
  HALF_YEARLY: 'Half-yearly',
  YEARLY: 'Yearly',
  BI_WEEKLY: 'Bi-weekly',
  WEEKLY: 'Weekly',
}

const SOURCE_LABELS = {
  SALARY: 'Salary',
  RENTAL: 'Rental',
  FREELANCE: 'Freelance',
  BUSINESS: 'Business',
  DIVIDEND: 'Dividend',
  INTEREST: 'Interest',
  OTHER: 'Other',
}

const SOURCE_VARIANTS = {
  SALARY: 'salary',
  RENTAL: 'rental',
  FREELANCE: 'equity',
  BUSINESS: 'info',
  DIVIDEND: 'accent',
  INTEREST: 'retirals',
  OTHER: 'default',
}

const EMPTY_BREAKDOWN = {}

/** Mirrors the backend's annualisation for income entries (design.md §11.6). */
function annualIncomeMultiplier(frequency) {
  switch ((frequency || '').toUpperCase()) {
    case 'YEARLY':
      return 1
    case 'HALF_YEARLY':
      return 2
    case 'QUARTERLY':
      return 4
    case 'MONTHLY':
      return 12
    case 'BI_WEEKLY':
      return 26
    case 'WEEKLY':
      return 52
    default:
      return 12
  }
}

function frequencyLabel(frequency) {
  return FREQUENCY_LABELS[frequency] || frequency || 'Monthly'
}

function savingsTone(savingsRate) {
  if (savingsRate >= 20) return 'positive'
  if (savingsRate >= 10) return 'neutral'
  return 'negative'
}

/**
 * ActionMenu — button + keyboard-reachable menu used for the entry chooser and
 * per-row edit/delete actions (design.md §11.6).
 */
export function ActionMenu({
  triggerText,
  triggerAriaLabel,
  triggerClassName = 'btn btn-secondary btn-sm',
  menuLabel,
  items,
}) {
  const [open, setOpen] = useState(false)
  const containerRef = useRef(null)
  const firstItemRef = useRef(null)

  useEffect(() => {
    if (!open) return undefined
    if (firstItemRef.current) firstItemRef.current.focus()

    const handlePointerDown = event => {
      if (containerRef.current && !containerRef.current.contains(event.target)) setOpen(false)
    }
    const handleKeyDown = event => {
      if (event.key === 'Escape') setOpen(false)
    }
    document.addEventListener('mousedown', handlePointerDown)
    document.addEventListener('keydown', handleKeyDown)
    return () => {
      document.removeEventListener('mousedown', handlePointerDown)
      document.removeEventListener('keydown', handleKeyDown)
    }
  }, [open])

  return (
    <div className="budget-menu-wrap" ref={containerRef}>
      <button
        type="button"
        className={triggerClassName}
        aria-haspopup="menu"
        aria-expanded={open}
        aria-label={triggerAriaLabel}
        onClick={() => setOpen(current => !current)}
      >
        {triggerText}
      </button>
      {open ? (
        <div className="budget-menu" role="menu" aria-label={menuLabel}>
          {items.map((item, index) => (
            <button
              key={item.label}
              ref={index === 0 ? firstItemRef : undefined}
              type="button"
              role="menuitem"
              className={`budget-menu__item${item.danger ? ' budget-menu__item--danger' : ''}`}
              onClick={() => {
                setOpen(false)
                item.onSelect()
              }}
            >
              {item.label}
            </button>
          ))}
        </div>
      ) : null}
    </div>
  )
}

function PageSkeleton() {
  return (
    <>
      <div className="page-header budget-header">
        <div>
          <div className="page-title">Cash Flow</div>
          <div className="page-meta">Income, spending and savings in one place</div>
        </div>
      </div>
      <div className="kpi-grid" aria-hidden="true">
        {[0, 1, 2, 3, 4].map(key => (
          <Skeleton key={key} variant="card" className="budget-skeleton" />
        ))}
      </div>
      <div className="card budget-skeleton-panel" aria-hidden="true">
        <Skeleton variant="chart" />
      </div>
    </>
  )
}

export default function BudgetPage() {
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
  const isMobile = useIsMobile()

  const [period, setPeriod] = useState('mo')
  const [tab, setTab] = useState('expenses')
  const [incomeForm, setIncomeForm] = useState({ open: false, item: null })
  const [expenseForm, setExpenseForm] = useState({ open: false, item: null })
  const [submitting, setSubmitting] = useState(false)
  const [formError, setFormError] = useState(null)
  const [confirming, setConfirming] = useState(null)
  const [deleting, setDeleting] = useState(false)

  const incomes = profile?.incomes || []
  const expenses = profile?.expenses || []
  const loading = (profileLoading && !profile) || (summaryLoading && !summary)
  const loadError = !profile && profileError ? profileError : null

  const reloadAll = async () => {
    await Promise.all([reloadProfile(), reloadDashboard()])
  }

  const incomePA = summary?.incomePA ?? 0
  const expensePA = summary?.expensePA ?? 0
  const savingsPA = summary?.savingsPA ?? 0
  const savingsRate = summary?.savingsRate ?? 0
  const totalMonthlyEmi = summary?.totalMonthlyEmi ?? 0
  const runwayMonths = summary?.runwayMonths ?? 0
  const runwayYears = summary?.runwayYears ?? 0
  const expenseByCategory = summary?.expenseByCategory ?? EMPTY_BREAKDOWN

  const factor = period === 'mo' ? 1 / 12 : 1
  const periodWord = period === 'mo' ? 'month' : 'year'
  const savingsCommitmentPA = expenseByCategory.SAVINGS ?? 0
  const spendingPA = expensePA

  const runwayText =
    runwayMonths > 0 ? `${runwayYears.toFixed(1)} yrs (${Math.round(runwayMonths)} mo)` : '—'

  const incomeAmountFor = income =>
    formatINR((income.amountInr ?? 0) * annualIncomeMultiplier(income.frequency) * factor)

  const allocation = useMemo(() => {
    const incomeAmount = incomePA * factor
    const entries = [
      { key: 'need', label: 'Need', amount: (expenseByCategory.NEED ?? 0) * factor },
      { key: 'want', label: 'Want', amount: (expenseByCategory.WANT ?? 0) * factor },
      { key: 'savings', label: 'Savings / SIP', amount: savingsCommitmentPA * factor },
    ]
    const allocated = entries.reduce((total, entry) => total + entry.amount, 0)
    const unallocated = Math.max(0, incomeAmount - allocated)
    if (incomeAmount > 0) {
      entries.push({ key: 'unallocated', label: 'Unallocated', amount: unallocated })
    }
    const denominator = Math.max(incomeAmount, allocated)
    return {
      entries: entries.map(entry => ({
        ...entry,
        width: denominator > 0 ? (entry.amount / denominator) * 100 : 0,
        share: incomeAmount > 0 ? (entry.amount / incomeAmount) * 100 : null,
      })),
      overBy: incomeAmount > 0 ? Math.max(0, allocated - incomeAmount) : 0,
      overPercent: incomeAmount > 0 ? Math.max(0, (allocated / incomeAmount - 1) * 100) : 0,
    }
  }, [expenseByCategory, factor, incomePA, savingsCommitmentPA])

  const openIncomeForm = item => {
    setFormError(null)
    setIncomeForm({ open: true, item })
  }

  const openExpenseForm = item => {
    setFormError(null)
    setExpenseForm({ open: true, item })
  }

  const handleSaveIncome = async payload => {
    const editing = Boolean(incomeForm.item)
    setSubmitting(true)
    setFormError(null)
    try {
      if (editing) await profileApi.updateIncome(incomeForm.item.id, payload)
      else await profileApi.addIncome(payload)
      await reloadAll()
      setIncomeForm({ open: false, item: null })
      toast(editing ? 'Income updated' : 'Income added', 'success')
    } catch (error) {
      setFormError(error.response?.data?.error || 'Could not save this income source.')
    } finally {
      setSubmitting(false)
    }
  }

  const handleSaveExpense = async payload => {
    const editing = Boolean(expenseForm.item)
    setSubmitting(true)
    setFormError(null)
    try {
      if (editing) await profileApi.updateExpense(expenseForm.item.id, payload)
      else await profileApi.addExpense(payload)
      await reloadAll()
      setExpenseForm({ open: false, item: null })
      toast(editing ? 'Expense updated' : 'Expense added', 'success')
    } catch (error) {
      setFormError(error.response?.data?.error || 'Could not save this expense.')
    } finally {
      setSubmitting(false)
    }
  }

  const handleConfirmDelete = async () => {
    if (!confirming) return
    setDeleting(true)
    try {
      if (confirming.type === 'income') await profileApi.deleteIncome(confirming.item.id)
      else await profileApi.deleteExpense(confirming.item.id)
      await reloadAll()
      toast(confirming.type === 'income' ? 'Income deleted' : 'Expense deleted', 'success')
      setConfirming(null)
    } catch (error) {
      toast(error.response?.data?.error || 'Could not delete this entry.', 'error')
    } finally {
      setDeleting(false)
    }
  }

  const retryLoad = () => {
    reloadProfile()
    reloadDashboard()
  }

  if (loading) return <PageSkeleton />

  if (loadError) {
    return (
      <ErrorState
        title="Cash flow unavailable"
        message="We could not load your budget. Please try again."
        onRetry={retryLoad}
      />
    )
  }

  if (summaryError && !summary) {
    return (
      <ErrorState
        title="Cash flow unavailable"
        message="We could not calculate your cash flow. Please try again."
        onRetry={retryLoad}
      />
    )
  }

  const entryItems = [
    { label: 'Add income', onSelect: () => openIncomeForm(null) },
    { label: 'Add expense', onSelect: () => openExpenseForm(null) },
  ]

  return (
    <>
      <div className="page-header budget-header">
        <div>
          <div className="page-title">Cash Flow</div>
          <div className="page-meta">Income, spending and savings · amounts in INR</div>
        </div>
        <div className="budget-header__actions">
          <SegmentedControl
            options={PERIOD_OPTIONS}
            value={period}
            onChange={setPeriod}
            ariaLabel="Amount period"
          />
          <ActionMenu
            triggerText="Add Entry"
            triggerClassName="btn btn-primary"
            menuLabel="Add an entry"
            items={entryItems}
          />
        </div>
      </div>

      <div className="kpi-grid">
        <MetricCard
          label="Net savings"
          value={
            <span className={savingsPA < 0 ? 'text-loss' : 'text-gain'}>
              {formatINR(savingsPA * factor)}
            </span>
          }
          deltaText="Income minus NEED + WANT"
          deltaTone={savingsTone(savingsRate)}
          hint={`Gross income minus NEED and WANT expenses per ${periodWord}. Savings / SIP commitments are excluded.`}
        />
        <MetricCard
          label="Savings rate"
          value={`${savingsRate.toFixed(1)}%`}
          deltaText={`${formatINR(savingsPA)} retained a year`}
          deltaTone={savingsTone(savingsRate)}
          hint="Share of gross income kept after spending. Savings / SIP commitments do not count as spending."
        />
        <MetricCard
          label="Gross income"
          value={formatINR(incomePA * factor)}
          deltaText={incomes.length === 1 ? '1 income source' : `${incomes.length} income sources`}
          hint="All income sources normalised to INR and shown per the selected period."
        />
        <MetricCard
          label="Liability EMIs"
          value={formatINR(totalMonthlyEmi * (period === 'mo' ? 1 : 12))}
          deltaText="Derived from Liabilities"
          hint="Total EMI from your liabilities. Read-only here so it is not counted twice as an expense."
        />
        <MetricCard
          label="Emergency runway"
          className="budget-runway-card"
          value={runwayText}
          deltaText="Liquid assets ÷ monthly NEED spending"
          deltaTone={runwayYears >= 3 ? 'positive' : runwayYears >= 1 ? 'neutral' : 'negative'}
          hint="How long liquid assets would cover essential (NEED) monthly expenses."
        />
      </div>

      <section className="card budget-allocation" aria-labelledby="budget-allocation-title">
        <div className="budget-card-head">
          <h2 className="card-title" id="budget-allocation-title">
            Gross-income allocation
            <Tooltip
              text="NEED, WANT and Savings / SIP amounts as a share of gross income. No target split is imposed."
              label="About gross-income allocation"
            />
          </h2>
          <span className="budget-period-chip">{period === 'mo' ? 'Monthly' : 'Annual'}</span>
        </div>

        {allocation.entries.some(entry => entry.amount > 0) ? (
          <>
            <div
              className="budget-bar"
              role="img"
              aria-label={allocation.entries
                .filter(entry => entry.amount > 0)
                .map(entry =>
                  entry.share == null
                    ? `${entry.label} ${formatINR(entry.amount)}`
                    : `${entry.label} ${entry.share.toFixed(1)}%`,
                )
                .join(', ')}
            >
              {allocation.entries
                .filter(entry => entry.amount > 0)
                .map(entry => (
                  <span
                    key={entry.key}
                    className={`budget-bar__seg budget-bar__seg--${entry.key}`}
                    style={{ width: `${entry.width}%` }}
                  />
                ))}
            </div>
            <div className="budget-legend">
              {allocation.entries
                .filter(entry => entry.amount > 0)
                .map(entry => (
                  <div key={entry.key} className="budget-legend__item">
                    <span
                      className={`budget-legend__swatch budget-bar__seg--${entry.key}`}
                      aria-hidden="true"
                    />
                    <span className="budget-legend__label">{entry.label}</span>
                    <span className="budget-legend__amount">{formatINR(entry.amount)}</span>
                    <span className="budget-legend__share">
                      {entry.share == null ? '—' : `${entry.share.toFixed(1)}%`}
                    </span>
                  </div>
                ))}
            </div>
            {allocation.overBy > 0 ? (
              <p className="budget-allocation__warning" role="status">
                Allocated spending exceeds gross income by {formatINR(allocation.overBy)} (
                {allocation.overPercent.toFixed(1)}%). The percentages above add up to more than
                100%.
              </p>
            ) : null}
            <p className="budget-allocation__note">
              Percentages are of gross income. Unallocated income is what remains after the three
              expense categories.
            </p>
          </>
        ) : (
          <EmptyState
            icon="◫"
            title="No expenses yet"
            description="Add expenses categorised as NEED, WANT or Savings / SIP to see how income is allocated."
            action={<Button onClick={() => openExpenseForm(null)}>Add expense</Button>}
          />
        )}
      </section>

      <div className="budget-toolbar">
        <SegmentedControl
          options={TAB_OPTIONS}
          value={tab}
          onChange={setTab}
          ariaLabel="Budget entries"
        />
        <span className="budget-toolbar__count">
          {tab === 'expenses'
            ? `${expenses.length} expense${expenses.length === 1 ? '' : 's'}`
            : `${incomes.length} income source${incomes.length === 1 ? '' : 's'}`}
        </span>
      </div>

      {tab === 'expenses' ? (
        expenses.length === 0 ? (
          <div className="card">
            <EmptyState
              icon="🧾"
              title="No expenses yet"
              description="Add monthly bills, EMIs, food and travel, or Savings / SIP commitments."
              action={<Button onClick={() => openExpenseForm(null)}>Add expense</Button>}
            />
          </div>
        ) : isMobile ? (
          <div>
            <div className="accordion-list">
              {expenses.map(expense => (
                <MobileAccordionRow
                  key={expense.id}
                  summaryLeft={
                    <>
                      <span style={{ fontWeight: 600 }}>{expense.name}</span>
                      <Badge variant={CATEGORY_VARIANTS[expense.category] || 'default'}>
                        {CATEGORY_LABELS[expense.category] || expense.category}
                      </Badge>
                    </>
                  }
                  summaryRight={
                    <span className="text-loss">
                      {formatINR(
                        (period === 'mo' ? expense.monthlyAmountINR : expense.annualAmountINR) ?? 0,
                      )}
                    </span>
                  }
                  actions={
                    <>
                      <Button variant="ghost" size="sm" onClick={() => openExpenseForm(expense)}>
                        Edit
                      </Button>
                      <Button
                        variant="danger"
                        size="sm"
                        onClick={() => setConfirming({ type: 'expense', item: expense })}
                      >
                        Delete
                      </Button>
                    </>
                  }
                >
                  <span className="accordion-detail-label">Category</span>
                  <span>{CATEGORY_LABELS[expense.category] || expense.category}</span>
                  <span className="accordion-detail-label">Frequency</span>
                  <span>{frequencyLabel(expense.frequency)}</span>
                </MobileAccordionRow>
              ))}
            </div>
            <div className="budget-totals">
              <div>
                <span>Total spending (excl. savings)</span>
                <strong>{formatINR(spendingPA * factor)}</strong>
              </div>
              <div>
                <span>Savings / SIP commitments</span>
                <strong>{formatINR(savingsCommitmentPA * factor)}</strong>
              </div>
            </div>
          </div>
        ) : (
          <div className="budget-table-wrap">
            <table className="data-table budget-table">
              <thead>
                <tr>
                  <th scope="col">Name</th>
                  <th scope="col">Category</th>
                  <th scope="col" className="budget-table__num">
                    Amount
                  </th>
                  <th scope="col">Frequency</th>
                  <th scope="col" aria-label="Actions" />
                </tr>
              </thead>
              <tbody>
                {expenses.map(expense => (
                  <tr key={expense.id}>
                    <td data-label="Name" className="budget-table__name">
                      {expense.name}
                    </td>
                    <td data-label="Category">
                      <Badge variant={CATEGORY_VARIANTS[expense.category] || 'default'}>
                        {CATEGORY_LABELS[expense.category] || expense.category}
                      </Badge>
                    </td>
                    <td data-label="Amount" className="budget-table__num text-loss">
                      {formatINR(
                        (period === 'mo' ? expense.monthlyAmountINR : expense.annualAmountINR) ?? 0,
                      )}
                    </td>
                    <td data-label="Frequency">
                      <span className="budget-frequency">{frequencyLabel(expense.frequency)}</span>
                    </td>
                    <td data-label="" className="budget-table__actions">
                      <ActionMenu
                        triggerText="⋯"
                        triggerAriaLabel={`Actions for ${expense.name}`}
                        triggerClassName="btn btn-secondary btn-sm budget-row-menu__trigger"
                        menuLabel={`Actions for ${expense.name}`}
                        items={[
                          { label: 'Edit', onSelect: () => openExpenseForm(expense) },
                          {
                            label: 'Delete',
                            danger: true,
                            onSelect: () => setConfirming({ type: 'expense', item: expense }),
                          },
                        ]}
                      />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
            <div className="budget-totals">
              <div>
                <span>Total spending (excl. savings)</span>
                <strong>{formatINR(spendingPA * factor)}</strong>
              </div>
              <div>
                <span>Savings / SIP commitments</span>
                <strong>{formatINR(savingsCommitmentPA * factor)}</strong>
              </div>
            </div>
          </div>
        )
      ) : incomes.length === 0 ? (
        <div className="card">
          <EmptyState
            icon="💼"
            title="No income sources yet"
            description="Add salary, rental income, freelance earnings or others so cash flow can be calculated."
            action={<Button onClick={() => openIncomeForm(null)}>Add income</Button>}
          />
        </div>
      ) : isMobile ? (
        <div>
          <div className="accordion-list">
            {incomes.map(income => (
              <MobileAccordionRow
                key={income.id}
                summaryLeft={
                  <Badge variant={SOURCE_VARIANTS[income.source] || 'default'}>
                    {SOURCE_LABELS[income.source] || income.source}
                  </Badge>
                }
                summaryRight={<span className="text-gain">{incomeAmountFor(income)}</span>}
                actions={
                  <>
                    <Button variant="ghost" size="sm" onClick={() => openIncomeForm(income)}>
                      Edit
                    </Button>
                    <Button
                      variant="danger"
                      size="sm"
                      onClick={() => setConfirming({ type: 'income', item: income })}
                    >
                      Delete
                    </Button>
                  </>
                }
              >
                <span className="accordion-detail-label">Source</span>
                <span>{SOURCE_LABELS[income.source] || income.source}</span>
                <span className="accordion-detail-label">Frequency</span>
                <span>{frequencyLabel(income.frequency)}</span>
              </MobileAccordionRow>
            ))}
          </div>
          <div className="budget-totals">
            <div>
              <span>Total income</span>
              <strong>{formatINR(incomePA * factor)}</strong>
            </div>
          </div>
        </div>
      ) : (
        <div className="budget-table-wrap">
          <table className="data-table budget-table">
            <thead>
              <tr>
                <th scope="col">Source</th>
                <th scope="col" className="budget-table__num">
                  Amount
                </th>
                <th scope="col">Frequency</th>
                <th scope="col" aria-label="Actions" />
              </tr>
            </thead>
            <tbody>
              {incomes.map(income => (
                <tr key={income.id}>
                  <td data-label="Source" className="budget-table__name">
                    <Badge variant={SOURCE_VARIANTS[income.source] || 'default'}>
                      {SOURCE_LABELS[income.source] || income.source}
                    </Badge>
                  </td>
                  <td data-label="Amount" className="budget-table__num text-gain">
                    {incomeAmountFor(income)}
                  </td>
                  <td data-label="Frequency">
                    <span className="budget-frequency">{frequencyLabel(income.frequency)}</span>
                  </td>
                  <td data-label="" className="budget-table__actions">
                    <ActionMenu
                      triggerText="⋯"
                      triggerAriaLabel={`Actions for ${SOURCE_LABELS[income.source] || income.source} income`}
                      triggerClassName="btn btn-secondary btn-sm budget-row-menu__trigger"
                      menuLabel={`Actions for ${SOURCE_LABELS[income.source] || income.source} income`}
                      items={[
                        { label: 'Edit', onSelect: () => openIncomeForm(income) },
                        {
                          label: 'Delete',
                          danger: true,
                          onSelect: () => setConfirming({ type: 'income', item: income }),
                        },
                      ]}
                    />
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <div className="budget-totals">
            <div>
              <span>Total income</span>
              <strong>{formatINR(incomePA * factor)}</strong>
            </div>
          </div>
        </div>
      )}

      <IncomeFormModal
        open={incomeForm.open}
        initial={incomeForm.item}
        onClose={() => setIncomeForm({ open: false, item: null })}
        onSubmit={handleSaveIncome}
        submitting={submitting}
        error={formError}
      />

      <ExpenseFormModal
        open={expenseForm.open}
        initial={expenseForm.item}
        onClose={() => setExpenseForm({ open: false, item: null })}
        onSubmit={handleSaveExpense}
        submitting={submitting}
        error={formError}
      />

      <ConfirmDialog
        open={Boolean(confirming)}
        title={confirming?.type === 'income' ? 'Delete income?' : 'Delete expense?'}
        message={
          confirming
            ? `“${confirming.item.name || SOURCE_LABELS[confirming.item.source] || 'This entry'}” will be removed. This cannot be undone.`
            : undefined
        }
        confirmLabel="Delete"
        destructive
        busy={deleting}
        onConfirm={handleConfirmDelete}
        onCancel={() => setConfirming(null)}
      />
    </>
  )
}
