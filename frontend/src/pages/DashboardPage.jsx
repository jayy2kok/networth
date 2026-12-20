import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import {
  Area,
  AreaChart,
  CartesianGrid,
  Cell,
  Pie,
  PieChart,
  ResponsiveContainer,
  Tooltip as ChartTooltip,
  XAxis,
  YAxis,
} from 'recharts'
import {
  Badge,
  Button,
  ChartShell,
  EmptyState,
  ErrorState,
  FireGauge,
  FireSavingsPaceCard,
  HeroNetWorth,
  MetricCard,
  SegmentedControl,
  Skeleton,
  Tooltip,
} from '../components'
import { useDashboard } from '../hooks/useDashboard'
import { useSnapshots } from '../hooks/useSnapshots'
import { formatCompact, formatINR } from '../utils/formatCurrency'
import { metricHint, metricLabel } from '../utils/metricLabels'
import { goalStatusLabel, goalStatusVariant } from '../utils/goalLabels'
import './DashboardPage.css'

const RANGE_OPTIONS = ['3M', '6M', '1Y', 'ALL']
const RANGE_MONTHS = { '3M': 3, '6M': 6, '1Y': 12 }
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

const CATEGORY_ORDER = [
  { key: 'DOMESTIC', label: 'Domestic', tone: 'positive' },
  { key: 'INTERNATIONAL', label: 'International', tone: 'info' },
  // Liquid is healthy liquidity, so it uses the info token, not amber (design.md §3.3).
  { key: 'LIQUID', label: 'Liquid', tone: 'info' },
  { key: 'METALS', label: 'Metals', tone: 'muted' },
]

/* Investment types from CalculationService, grouped into the design.md §11.3 asset classes. */
const TYPE_GROUPS = [
  { label: 'Equity', keys: ['EQUITY'] },
  { label: 'MF / ETF', keys: ['ETF', 'MUTUAL_FUND'] },
  { label: 'Debt / Bonds', keys: ['BONDS', 'DEBT'] },
  { label: 'Fixed deposits', keys: ['FIXED_DEPOSITS'] },
  { label: 'Retirals', keys: ['RETIRALS'] },
  { label: 'Cash equivalent', keys: ['CASH_EQUIVALENT'] },
  { label: 'Metals', keys: ['METALS'] },
  { label: 'Crypto', keys: ['CRYPTO'] },
]

const EXPENSE_ORDER = [
  { key: 'NEED', label: 'Need', color: 'var(--color-info)' },
  { key: 'WANT', label: 'Want', color: 'var(--color-warning)' },
  { key: 'SAVINGS', label: 'Savings', color: 'var(--color-positive)' },
]

function toISODate(date) {
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

function todayISO() {
  return toISODate(new Date())
}

function formatFullDate(value) {
  if (!value) return ''
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return ''
  return new Intl.DateTimeFormat('en-IN', {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  }).format(date)
}

function renderDateTick(value) {
  if (!value) return ''
  const [year, month] = String(value).split('-')
  const monthName = MONTH_NAMES[Number(month) - 1]
  if (!monthName || !year) return ''
  return `${monthName} '${year.slice(2)}`
}

function renderInrTick(value) {
  return formatCompact(value)
}

function sortSnapshotsAscending(snapshots) {
  return [...snapshots].sort((a, b) =>
    String(a.snapshotDate ?? '').localeCompare(String(b.snapshotDate ?? '')),
  )
}

function filterByRange(orderedSnapshots, range) {
  const months = RANGE_MONTHS[range]
  if (!months) return orderedSnapshots
  const now = new Date()
  const cutoff = toISODate(new Date(now.getFullYear(), now.getMonth() - months, 1))
  return orderedSnapshots.filter(snapshot => String(snapshot.snapshotDate) >= cutoff)
}

/** Delta versus the previous snapshot; returns null when there is nothing honest to compare. */
function deltaOf(current, previous) {
  if (previous == null || Number.isNaN(Number(previous))) return null
  const diff = Number(current) - Number(previous)
  if (Number.isNaN(diff)) return null
  if (Math.abs(diff) < 1) return { text: 'No change vs previous snapshot', tone: 'neutral' }
  const arrow = diff > 0 ? '↑' : '↓'
  return {
    text: `${arrow} ${formatINR(Math.abs(diff))} vs previous snapshot`,
    tone: diff > 0 ? 'positive' : 'negative',
  }
}

function NetWorthTooltip({ active, payload, label }) {
  if (!active || !payload?.length) return null
  const byKey = Object.fromEntries(payload.map(item => [item.dataKey, item.value]))
  const rows = [
    { key: 'netWorth', label: 'Net worth', color: 'var(--color-positive)' },
    { key: 'assets', label: 'Gross assets', color: 'var(--color-info)' },
    { key: 'liabilities', label: 'Liabilities', color: 'var(--color-negative)' },
  ]
  return (
    <div className="dashboard-tooltip">
      <div className="dashboard-tooltip__date">{formatFullDate(label)}</div>
      {rows.map(row => (
        <div className="dashboard-tooltip__row" key={row.key}>
          <span className="dashboard-tooltip__label">
            <span
              className="dashboard-tooltip__swatch"
              style={{ background: row.color }}
              aria-hidden="true"
            />
            {row.label}
          </span>
          <span className="dashboard-tooltip__value">{formatINR(byKey[row.key])}</span>
        </div>
      ))}
    </div>
  )
}

function ExpenseTooltip({ active, payload }) {
  if (!active || !payload?.length) return null
  const [item] = payload
  return (
    <div className="dashboard-tooltip">
      <div className="dashboard-tooltip__row">
        <span className="dashboard-tooltip__label">{item.name}</span>
        <span className="dashboard-tooltip__value">{formatINR(item.value)}</span>
      </div>
      <div className="dashboard-tooltip__meta">
        {Number(item.payload?.share ?? 0).toFixed(1)}% of annual expenses
      </div>
    </div>
  )
}

function DashboardPanel({ title, hint, children, className = '', trailing }) {
  return (
    <section className={`dashboard-panel ${className}`.trim()}>
      <header className="dashboard-panel__head">
        <h3 className="dashboard-panel__title">
          {title}
          {hint ? <Tooltip text={hint} label={`About ${title}`} /> : null}
        </h3>
        {trailing ? <div className="dashboard-panel__actions">{trailing}</div> : null}
      </header>
      {children}
    </section>
  )
}

function DashboardSkeleton() {
  return (
    <div className="dashboard-page dashboard-charts-theme" aria-busy="true">
      <div className="dashboard-top">
        <div className="dashboard-panel dashboard-skeleton">
          <Skeleton variant="title" />
          <Skeleton variant="text" className="dashboard-skeleton__hero" />
          <Skeleton variant="text" />
          <Skeleton variant="text" />
        </div>
        <div className="dashboard-panel dashboard-skeleton">
          <Skeleton variant="title" />
          <Skeleton variant="chart" />
        </div>
      </div>
      <div className="dashboard-kpis">
        {['savings', 'liquidity', 'investments', 'physical'].map(name => (
          <Skeleton key={name} variant="card" />
        ))}
      </div>
      <div className="dashboard-analytics">
        {['category', 'asset-class', 'expense'].map(name => (
          <div className="dashboard-panel dashboard-skeleton" key={name}>
            <Skeleton variant="title" />
            <Skeleton variant="card" />
          </div>
        ))}
      </div>
      <div className="dashboard-panel dashboard-skeleton">
        <Skeleton variant="title" />
        <Skeleton variant="card" />
      </div>
    </div>
  )
}

export default function DashboardPage() {
  const { summary, loading, error, reload } = useDashboard()
  const { snapshots, taking, takeSnapshot, loading: snapshotsLoading } = useSnapshots()
  const [range, setRange] = useState('1Y')
  const navigate = useNavigate()

  if (loading || snapshotsLoading) return <DashboardSkeleton />

  if (error || !summary) {
    return (
      <div className="dashboard-page">
        <ErrorState
          title="Could not load your dashboard"
          message="We could not load your financial summary. Check your connection and try again."
          onRetry={reload}
        />
      </div>
    )
  }

  const s = summary
  const today = todayISO()
  const orderedSnapshots = sortSnapshotsAscending(snapshots)
  const latestSnapshot =
    orderedSnapshots.length > 0 ? orderedSnapshots[orderedSnapshots.length - 1] : null
  const rangeSnapshots = filterByRange(orderedSnapshots, range)
  const chartData = rangeSnapshots.map(snapshot => ({
    date: snapshot.snapshotDate,
    netWorth: Math.round(snapshot.netWorth),
    assets: Math.round(snapshot.totalAssets),
    liabilities: Math.round(snapshot.totalLiabilities),
  }))
  const chartEmptyText =
    orderedSnapshots.length > 0
      ? 'No snapshots in this range. Choose a longer range or take a new snapshot.'
      : 'Take a snapshot to start your history.'

  const netWorthDeltaAmount = latestSnapshot ? s.netWorth - latestSnapshot.netWorth : null
  const netWorthDeltaPercent =
    latestSnapshot && latestSnapshot.netWorth !== 0
      ? (netWorthDeltaAmount / Math.abs(latestSnapshot.netWorth)) * 100
      : null
  const previousPhysicalAssets = latestSnapshot
    ? Number(latestSnapshot.totalAssets) - Number(latestSnapshot.totalInvestments)
    : null
  const liquidityDelta = deltaOf(s.liquidAssets, latestSnapshot?.liquidAssets)
  const investmentsDelta = deltaOf(s.totalInvestments, latestSnapshot?.totalInvestments)
  const physicalDelta = deltaOf(s.totalAssetValue, previousPhysicalAssets)

  const categoryDenominator = Number(s.totalInvestments) || 0
  const categoryRows = CATEGORY_ORDER.map(item => {
    const value = Number(s.investmentByCategory?.[item.key]) || 0
    return {
      ...item,
      value,
      share: categoryDenominator > 0 ? (value / categoryDenominator) * 100 : 0,
    }
  })
  const hasCategoryData =
    categoryDenominator > 0 && categoryRows.some(category => category.value > 0)

  const typeRows = TYPE_GROUPS.map(group => ({
    label: group.label,
    value: group.keys.reduce((sum, key) => sum + (Number(s.investmentByType?.[key]) || 0), 0),
  }))
    .filter(group => group.value > 0)
    .sort((a, b) => b.value - a.value)
  const typeMax = typeRows.reduce((max, group) => Math.max(max, group.value), 0)

  const expenseRows = EXPENSE_ORDER.map(item => ({
    ...item,
    value: Number(s.expenseByCategory?.[item.key]) || 0,
  }))
  const expenseTotal = expenseRows.reduce((sum, item) => sum + item.value, 0)
  const expenseChartData = expenseRows
    .filter(item => item.value > 0)
    .map(item => ({
      name: item.label,
      value: item.value,
      share: expenseTotal > 0 ? (item.value / expenseTotal) * 100 : 0,
      fill: item.color,
    }))

  const emergencyTarget = Number(s.emergencyFundTarget) || 0
  const emergencySurplus = Number(s.emergencySurplus) || 0
  const emergencyCoverage =
    emergencyTarget > 0 ? (Number(s.liquidAssets) / emergencyTarget) * 100 : null
  const emergencyCoverageBar = emergencyCoverage == null ? 0 : Math.min(100, emergencyCoverage)

  const goals = s.goalsSummary
  const goalItems = goals?.items ?? []
  const goalTotal = goals?.total ?? goalItems.length
  const goalProgressPct =
    goals && Number(goals.totalTargetInr) > 0
      ? Math.min(100, (Number(goals.totalCurrentInr) / Number(goals.totalTargetInr)) * 100)
      : 0
  const topGoals = [...goalItems]
    .sort((a, b) => (b.fundedPct ?? 0) - (a.fundedPct ?? 0))
    .slice(0, 3)

  const expenseAriaLabel = expenseRows
    .filter(item => item.value > 0)
    .map(item => `${item.label} ${formatINR(item.value)}`)
    .join(', ')

  const lastChartPoint = chartData.length > 0 ? chartData[chartData.length - 1] : null

  return (
    <div className="dashboard-page dashboard-charts-theme">
      <div className="dashboard-top">
        <div className="dashboard-hero">
          <HeroNetWorth
            amount={s.netWorth}
            deltaAmount={netWorthDeltaAmount}
            deltaPercent={netWorthDeltaPercent}
            grossAssets={s.totalAssets}
            liabilities={s.totalLiabilities}
            asOf={today}
            onSnapshot={takeSnapshot}
            snapshotting={taking}
          >
            <p className="dashboard-note">
              Gross assets include investments ({formatINR(s.totalInvestments)}) plus physical
              assets ({formatINR(s.totalAssetValue)}).
            </p>
          </HeroNetWorth>
        </div>

        <ChartShell
          title="Net worth over time"
          hint="Net worth from your snapshots, with gross assets and liabilities for context."
          className="dashboard-networth"
          tools={
            <SegmentedControl
              options={RANGE_OPTIONS}
              value={range}
              onChange={setRange}
              ariaLabel="Net-worth history range"
            />
          }
          isEmpty={chartData.length === 0}
          emptyText={chartEmptyText}
        >
          <div
            className="dashboard-chart"
            role="img"
            aria-label={`Net worth over time. Latest snapshot net worth ${formatINR(
              lastChartPoint?.netWorth,
            )}, gross assets ${formatINR(lastChartPoint?.assets)}, liabilities ${formatINR(
              lastChartPoint?.liabilities,
            )}.`}
          >
            <ResponsiveContainer width="100%" height="100%">
              <AreaChart data={chartData} margin={{ top: 8, right: 8, bottom: 26, left: 0 }}>
                <defs>
                  <linearGradient id="netWorthAreaGradient" x1="0" y1="0" x2="0" y2="1">
                    <stop offset="0%" stopColor="var(--color-positive)" stopOpacity={0.32} />
                    <stop offset="100%" stopColor="var(--color-positive)" stopOpacity={0} />
                  </linearGradient>
                </defs>
                <CartesianGrid
                  strokeDasharray="3 4"
                  stroke="var(--color-border)"
                  strokeOpacity={0.6}
                  vertical={false}
                />
                <XAxis
                  dataKey="date"
                  tickFormatter={renderDateTick}
                  tick={{ fontSize: 11, fill: 'var(--color-text-muted)' }}
                  tickLine={false}
                  axisLine={{ stroke: 'var(--color-border)' }}
                  minTickGap={24}
                />
                <YAxis
                  tickFormatter={renderInrTick}
                  tick={{ fontSize: 11, fill: 'var(--color-text-muted)' }}
                  tickLine={false}
                  axisLine={false}
                  width={64}
                />
                <ChartTooltip
                  content={<NetWorthTooltip />}
                  cursor={{ stroke: 'var(--color-border-strong)', strokeDasharray: '3 3' }}
                />
                <Area
                  type="monotone"
                  dataKey="netWorth"
                  name="Net worth"
                  stroke="var(--color-positive)"
                  strokeWidth={2.5}
                  fill="url(#netWorthAreaGradient)"
                  isAnimationActive={false}
                  dot={chartData.length === 1 ? { r: 4, fill: 'var(--color-positive)' } : false}
                  activeDot={{ r: 5 }}
                />
                <Area
                  type="monotone"
                  dataKey="assets"
                  name="Gross assets"
                  stroke="var(--color-info)"
                  strokeWidth={1.5}
                  strokeDasharray="5 4"
                  fill="transparent"
                  fillOpacity={0}
                  isAnimationActive={false}
                  dot={false}
                />
                <Area
                  type="monotone"
                  dataKey="liabilities"
                  name="Liabilities"
                  stroke="var(--color-negative)"
                  strokeWidth={1.5}
                  strokeDasharray="5 4"
                  fill="transparent"
                  fillOpacity={0}
                  isAnimationActive={false}
                  dot={false}
                />
              </AreaChart>
            </ResponsiveContainer>
          </div>
          <div className="dashboard-legend" aria-hidden="true">
            <span className="dashboard-legend__item">
              <span className="dashboard-legend__swatch dashboard-tone-positive" />
              Net worth
            </span>
            <span className="dashboard-legend__item">
              <span className="dashboard-legend__swatch dashboard-legend__swatch--dashed dashboard-tone-info" />
              Gross assets
            </span>
            <span className="dashboard-legend__item">
              <span className="dashboard-legend__swatch dashboard-legend__swatch--dashed dashboard-tone-negative" />
              Liabilities
            </span>
          </div>
        </ChartShell>

        <DashboardPanel
          title="FIRE progress"
          hint={metricHint('fireProgress')}
          className="dashboard-fire"
        >
          <FireGauge
            achievedPct={s.fireProgress}
            target={s.fireAmount}
            stillNeed={s.fireDiff}
            yearsToFire={s.yearsToFire}
            runwayYears={s.runwayYears}
            currentAge={s.currentAge}
            retirementAge={s.retirementAge}
            onEditRetirement={() => navigate('/settings')}
          />
          {s.runwayMonths != null ? (
            <p className="dashboard-panel__note">
              Liquid assets cover {Number(s.runwayMonths).toFixed(0)} months of essential NEED
              expenses and loan EMIs.
            </p>
          ) : null}
        </DashboardPanel>
      </div>

      <div className="dashboard-kpis">
        <FireSavingsPaceCard />
        <MetricCard
          label={metricLabel('liquidAssets')}
          value={formatINR(s.liquidAssets)}
          hint={metricHint('liquidAssets')}
          deltaText={liquidityDelta?.text}
          deltaTone={liquidityDelta?.tone}
        />
        <MetricCard
          label={`${metricLabel('totalInvestments')} total`}
          value={formatINR(s.totalInvestments)}
          hint={metricHint('totalInvestments')}
          deltaText={investmentsDelta?.text}
          deltaTone={investmentsDelta?.tone}
        />
        <MetricCard
          label={metricLabel('totalAssetValue')}
          value={formatINR(s.totalAssetValue)}
          hint={metricHint('totalAssetValue')}
          deltaText={physicalDelta?.text}
          deltaTone={physicalDelta?.tone}
        >
          Real estate {formatINR(s.totalRealEstate)}
        </MetricCard>
      </div>

      <div className="dashboard-analytics">
        <DashboardPanel
          title="Category mix"
          hint="Current value of your investments grouped by category tag. The denominator is your total investments, so shares can add up to more than 100% when a holding carries several tags."
        >
          {hasCategoryData ? (
            <>
              <div className="dashboard-mix">
                {categoryRows.map(category => (
                  <div className="dashboard-mix__row" key={category.key}>
                    <div className="dashboard-mix__name">
                      <span className="dashboard-mix__label">{category.label}</span>
                      <span className="dashboard-mix__value">{formatINR(category.value)}</span>
                    </div>
                    <div className="dashboard-mix__track" aria-hidden="true">
                      <div
                        className={`dashboard-mix__fill dashboard-tone-${category.tone}`}
                        style={{ width: `${Math.min(100, category.share)}%` }}
                      />
                    </div>
                    <span className="dashboard-mix__share">{category.share.toFixed(1)}%</span>
                  </div>
                ))}
              </div>
              <p className="dashboard-panel__note">
                Shares can add up to more than 100% because one holding can carry several tags.
              </p>
            </>
          ) : (
            <EmptyState
              icon="◎"
              title="No tagged investments"
              description="Tag holdings as Domestic, International, Liquid, or Metals to see the mix."
            />
          )}
        </DashboardPanel>

        <DashboardPanel
          title="Asset-class mix"
          hint="Current value of your investments grouped by type."
        >
          {typeRows.length > 0 ? (
            <div className="dashboard-bars">
              {typeRows.map(group => (
                <div className="dashboard-bar" key={group.label}>
                  <span className="dashboard-bar__label">{group.label}</span>
                  <span className="dashboard-bar__track" aria-hidden="true">
                    <span
                      className="dashboard-bar__fill"
                      style={{ width: `${typeMax > 0 ? (group.value / typeMax) * 100 : 0}%` }}
                    />
                  </span>
                  <span className="dashboard-bar__value">{formatINR(group.value)}</span>
                </div>
              ))}
            </div>
          ) : (
            <EmptyState
              icon="▤"
              title="No investments yet"
              description="Add holdings on the Investments page to see the asset-class mix."
            />
          )}
        </DashboardPanel>

        <DashboardPanel
          title="Expense split"
          hint="Annual expenses split into needs, wants and savings commitments."
        >
          {expenseTotal > 0 ? (
            <>
              <div
                className="dashboard-donut"
                role="img"
                aria-label={`Annual expenses ${formatINR(expenseTotal)}. ${expenseAriaLabel}.`}
              >
                <ResponsiveContainer width="100%" height={220}>
                  <PieChart>
                    <Pie
                      data={expenseChartData}
                      dataKey="value"
                      nameKey="name"
                      innerRadius={60}
                      outerRadius={86}
                      paddingAngle={2}
                      stroke="var(--color-surface-card)"
                      strokeWidth={2}
                      animationBegin={0}
                      animationDuration={200}
                    >
                      {expenseChartData.map(item => (
                        <Cell key={item.name} fill={item.fill} />
                      ))}
                    </Pie>
                    <ChartTooltip content={<ExpenseTooltip />} />
                  </PieChart>
                </ResponsiveContainer>
                <div className="dashboard-donut__center" aria-hidden="true">
                  <span className="dashboard-donut__total">{formatINR(expenseTotal)}</span>
                  <span className="dashboard-donut__caption">per year</span>
                </div>
              </div>
              <ul className="dashboard-expense-legend">
                {expenseRows.map(item => (
                  <li className="dashboard-expense-legend__row" key={item.key}>
                    <span
                      className="dashboard-dot"
                      style={{ color: item.color }}
                      aria-hidden="true"
                    />
                    <span className="dashboard-expense-legend__label">{item.label}</span>
                    <span className="dashboard-expense-legend__value">{formatINR(item.value)}</span>
                    <span className="dashboard-expense-legend__pct">
                      {expenseTotal > 0
                        ? `${((item.value / expenseTotal) * 100).toFixed(1)}%`
                        : '0.0%'}
                    </span>
                  </li>
                ))}
              </ul>
            </>
          ) : (
            <EmptyState
              icon="◔"
              title="No expenses recorded"
              description="Add expenses in Budget to see the Need, Want, and Savings split."
            />
          )}
        </DashboardPanel>
      </div>

      <DashboardPanel
        title="Goals"
        hint="Savings goals and how close each one is to its target, computed in your dashboard summary."
        trailing={
          goalTotal > 0 ? (
            <Link to="/goals" className="dashboard-panel__link">
              View all goals →
            </Link>
          ) : null
        }
      >
        {goalTotal === 0 ? (
          <EmptyState
            icon="◎"
            title="No goals yet"
            description="Set a savings target — an emergency reserve, a home, retirement — and track progress towards it."
            action={<Button onClick={() => navigate('/goals')}>Create your first goal</Button>}
          />
        ) : (
          <div className="dashboard-goals">
            <div className="dashboard-goals__summary">
              <div className="dashboard-stat">
                <span className="dashboard-stat__label">Goals</span>
                <span className="dashboard-stat__value">{goalTotal}</span>
              </div>
              <div className="dashboard-coverage">
                <div className="dashboard-coverage__head">
                  <span className="dashboard-coverage__label">Aggregate progress</span>
                  <span className="dashboard-coverage__value">{goalProgressPct.toFixed(0)}%</span>
                </div>
                <div className="dashboard-coverage__track" aria-hidden="true">
                  <div
                    className={`dashboard-coverage__fill${
                      (goals?.total ?? 0) > 0 &&
                      ((goals?.behind ?? 0) === 0 || goalProgressPct >= 100)
                        ? ' is-funded'
                        : ''
                    }`}
                    style={{ width: `${goalProgressPct}%` }}
                  />
                </div>
              </div>
              <p className="dashboard-panel__note dashboard-goals-note">
                {formatINR(goals?.totalCurrentInr)} saved of {formatINR(goals?.totalTargetInr)}{' '}
                target.
                <span
                  className={`dashboard-goals__allocator${
                    goals?.autoAssignGoals ? ' dashboard-goals__allocator--on' : ''
                  }`}
                >
                  <span className="dashboard-goals__allocator-dot" aria-hidden="true" />
                  {goals?.autoAssignGoals
                    ? `Auto-assign ON · ${formatINR(
                        goals?.unallocatedInvestmentsInr,
                      )} unallocated investments`
                    : 'Auto-assign OFF'}
                </span>
              </p>
              <div className="dashboard-goals__counts">
                <div className="dashboard-stat">
                  <span className="dashboard-stat__label">On track</span>
                  <span className="dashboard-stat__value dashboard-tone-positive">
                    {goals?.onTrack ?? 0}
                  </span>
                </div>
                <div className="dashboard-stat">
                  <span className="dashboard-stat__label">Behind</span>
                  <span className="dashboard-stat__value dashboard-tone-negative">
                    {goals?.behind ?? 0}
                  </span>
                </div>
                <div className="dashboard-stat">
                  <span className="dashboard-stat__label">Completed</span>
                  <span className="dashboard-stat__value dashboard-tone-positive">
                    {goals?.completed ?? 0}
                  </span>
                </div>
              </div>
            </div>

            <div className="dashboard-goals__list">
              <h4 className="dashboard-goals__subtitle">Most funded</h4>
              {topGoals.map(goal => (
                <div className="dashboard-goal" key={goal.id}>
                  <div className="dashboard-goal__row">
                    <span className="dashboard-goal__name">{goal.name}</span>
                    <Badge variant={goalStatusVariant(goal.status)}>
                      {goalStatusLabel(goal.status)}
                    </Badge>
                  </div>
                  <div
                    className="dashboard-coverage__track"
                    role="progressbar"
                    aria-valuemin="0"
                    aria-valuemax="100"
                    aria-valuenow={goal.fundedPct ?? 0}
                    aria-label={`${goal.name} is ${goal.fundedPct ?? 0}% funded`}
                  >
                    <div
                      className={`dashboard-coverage__fill${
                        goal.status !== 'BEHIND' ? ' is-funded' : ''
                      }`}
                      style={{ width: `${goal.fundedPct ?? 0}%` }}
                    />
                  </div>
                  <div className="dashboard-goal__meta">
                    <span className="dashboard-goal__pct">
                      {(goal.fundedPct ?? 0).toFixed(0)}% funded
                    </span>
                    <span className="dashboard-goal__amount">
                      {formatINR(goal.effectiveCurrentInr ?? goal.currentValueInr)} of{' '}
                      {formatINR(goal.targetAmountInr)}
                    </span>
                  </div>
                </div>
              ))}
            </div>
          </div>
        )}
      </DashboardPanel>

      <DashboardPanel title="Emergency fund" hint={metricHint('emergencyFund')}>
        <div className="dashboard-emergency">
          <div className="dashboard-emergency__stats">
            <div className="dashboard-stat">
              <span className="dashboard-stat__label">6-month target</span>
              <span className="dashboard-stat__value">{formatINR(emergencyTarget)}</span>
            </div>
            <div className="dashboard-stat">
              <span className="dashboard-stat__label">Liquid assets</span>
              <span className="dashboard-stat__value">{formatINR(s.liquidAssets)}</span>
            </div>
            <div className="dashboard-stat">
              <span className="dashboard-stat__label">Surplus over target</span>
              <span
                className={`dashboard-stat__value ${
                  emergencySurplus < 0 ? 'dashboard-tone-negative' : 'dashboard-tone-positive'
                }`}
              >
                {formatINR(emergencySurplus)}
              </span>
            </div>
          </div>

          <div className="dashboard-coverage">
            <div className="dashboard-coverage__head">
              <span className="dashboard-coverage__label">Coverage</span>
              <span className="dashboard-coverage__value">
                {emergencyCoverage == null ? '—' : `${emergencyCoverage.toFixed(0)}%`}
              </span>
            </div>
            <div className="dashboard-coverage__track" aria-hidden="true">
              <div
                className={`dashboard-coverage__fill${
                  emergencyCoverage != null && emergencyCoverage >= 100 ? ' is-funded' : ''
                }`}
                style={{ width: `${emergencyCoverageBar}%` }}
              />
            </div>
            <p className="dashboard-panel__note">
              Target is six months of essential NEED expenses and loan EMIs. Coverage compares
              liquid assets against that target.
            </p>
          </div>
        </div>
      </DashboardPanel>
    </div>
  )
}
