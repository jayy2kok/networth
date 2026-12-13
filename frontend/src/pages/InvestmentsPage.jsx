import { useCallback, useEffect, useRef, useState } from 'react'
import { useSearchParams } from 'react-router-dom'

import {
  Button,
  ConfirmDialog,
  EmptyState,
  ErrorState,
  FilterChip,
  FilterChipRow,
  HoldingGroup,
  ImportStrip,
  InvestmentFormModal,
  MetricCard,
  SegmentedControl,
  Skeleton,
  useToast,
  ZerodhaCredentialsModal,
} from '../components'
import CasDropZone from '../components/common/CasDropZone'
import TransactionHistoryModal from '../components/common/TransactionHistoryModal'
import { groupTotals, holdingCurrentValue, holdingPnl } from '../components/domain/holdingMath'
import { useAuth } from '../context/AuthContext'
import useIsMobile from '../hooks/useIsMobile'
import { useProfile } from '../hooks/useProfile'
import { invalidateFinancialData } from '../hooks/useSharedFinancialData'
import * as profileApi from '../services/profile'
import * as zerodhaApi from '../services/zerodha'
import { formatINR, formatPercent } from '../utils/formatCurrency'
import './InvestmentsPage.css'

/**
 * Portfolio groups in display order (design.md §11.4). BONDS and DEBT share one
 * "Bonds & debt" group, matching the group labels in HoldingGroup.
 */
const GROUP_DEFS = [
  { key: 'EQUITY', label: 'Equity', types: ['EQUITY'] },
  { key: 'MUTUAL_FUND', label: 'Mutual funds', types: ['MUTUAL_FUND'] },
  { key: 'ETF', label: 'ETFs', types: ['ETF'] },
  { key: 'BONDS', label: 'Bonds & debt', types: ['BONDS', 'DEBT'] },
  { key: 'FIXED_DEPOSITS', label: 'Fixed deposits', types: ['FIXED_DEPOSITS'] },
  { key: 'CASH_EQUIVALENT', label: 'Cash equivalent', types: ['CASH_EQUIVALENT'] },
  { key: 'RETIRALS', label: 'Retirals', types: ['RETIRALS'] },
]

const GROUP_BY_TYPE = GROUP_DEFS.reduce((map, group) => {
  group.types.forEach(type => map.set(type, group))
  return map
}, new Map())

const CATEGORY_FILTERS = ['DOMESTIC', 'INTERNATIONAL', 'LIQUID', 'METALS']

const SOURCE_OPTIONS = [
  { value: '', label: 'All' },
  { value: 'MANUAL', label: 'Manual' },
  { value: 'CAS_IMPORT', label: 'CAS' },
  { value: 'ZERODHA', label: 'Zerodha' },
]

const SORT_OPTIONS = [
  { value: 'default', label: 'Default order' },
  { value: 'value', label: 'Current value' },
  { value: 'pnl', label: 'P&L %' },
  { value: 'name', label: 'Name' },
]

const IDLE_IMPORT = { state: 'idle', action: null, message: null, summary: null }
const SKELETON_KEYS = ['alpha', 'beta', 'gamma', 'delta']
const GROUP_SKELETON_KEYS = ['one', 'two', 'three']

function formatRatio(value) {
  if (!Number.isFinite(value)) return '—'
  return `${value.toFixed(1)}%`
}

function SearchIcon() {
  return (
    <svg
      width="18"
      height="18"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      strokeLinecap="round"
      aria-hidden="true"
      focusable="false"
    >
      <circle cx="11" cy="11" r="7" />
      <path d="m20 20-3.5-3.5" />
    </svg>
  )
}

function ChevronIcon() {
  return (
    <svg
      className="investments-dim-pill__chevron"
      width="14"
      height="14"
      viewBox="0 0 16 16"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.8"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      focusable="false"
    >
      <path d="m4 6 4 4 4-4" />
    </svg>
  )
}

function humanizeCategory(category) {
  return category.charAt(0) + category.slice(1).toLowerCase()
}

function groupHoldings(holdings) {
  const groups = []
  GROUP_DEFS.forEach(definition => {
    const matches = holdings.filter(holding => definition.types.includes(holding.investmentType))
    if (matches.length > 0) {
      groups.push({ key: definition.key, holdings: matches })
    }
  })

  const ungrouped = holdings.filter(holding => !GROUP_BY_TYPE.has(holding.investmentType))
  if (ungrouped.length > 0) {
    groups.push({ key: 'OTHER', holdings: ungrouped })
  }
  return groups
}

function compareHoldings(first, second, sortBy, direction) {
  const factor = direction === 'asc' ? 1 : -1
  if (sortBy === 'name') {
    return (first.name || '').localeCompare(second.name || '') * factor
  }
  if (sortBy === 'value') {
    return (holdingCurrentValue(first) - holdingCurrentValue(second)) * factor
  }
  const firstPercent = holdingPnl(first).percent
  const secondPercent = holdingPnl(second).percent
  const firstValue = firstPercent == null ? Number.NEGATIVE_INFINITY : firstPercent
  const secondValue = secondPercent == null ? Number.NEGATIVE_INFINITY : secondPercent
  return (firstValue - secondValue) * factor
}

export default function InvestmentsPage() {
  const isMobile = useIsMobile()
  const { isDemo } = useAuth()
  const { profile, loading, error, reload } = useProfile()
  const { toast } = useToast()
  const [searchParams, setSearchParams] = useSearchParams()

  const [search, setSearch] = useState('')
  const [searchOpen, setSearchOpen] = useState(false)
  const [typeGroupKey, setTypeGroupKey] = useState('')
  const [categoryFilter, setCategoryFilter] = useState(searchParams.get('filter') || '')
  const [sourceFilter, setSourceFilter] = useState('')
  const [sortBy, setSortBy] = useState('default')
  const [sortDirection, setSortDirection] = useState('desc')
  const [openTray, setOpenTray] = useState(null)

  const [importState, setImportState] = useState(IDLE_IMPORT)
  const [zerodhaCreds, setZerodhaCreds] = useState({
    status: null,
    modalOpen: false,
    pendingSyncAfterSave: false,
    guideOnly: false,
  })
  const [casOpen, setCasOpen] = useState(false)
  const [casFile, setCasFile] = useState(null)
  const [refreshing, setRefreshing] = useState(false)

  const [formState, setFormState] = useState({
    open: false,
    initial: null,
    submitting: false,
    error: null,
  })
  const [confirm, setConfirm] = useState({ open: false, holding: null, busy: false })
  const [history, setHistory] = useState({ open: false, holding: null })

  const searchInputRef = useRef(null)
  const callbackHandled = useRef(false)

  // Reload the shared profile *and* dashboard stores after any mutation so the
  // Sidebar net-worth card and dashboard KPIs stay in sync (review-c D6).
  const refreshData = useCallback(() => invalidateFinancialData(), [])

  // Keep the category filter in step with ?filter= links (Dashboard → Liquid).
  useEffect(() => {
    const fromUrl = searchParams.get('filter') || ''
    setCategoryFilter(current => (current === fromUrl ? current : fromUrl))
  }, [searchParams])

  useEffect(() => {
    if (searchOpen) searchInputRef.current?.focus()
  }, [searchOpen])

  // Complete a Zerodha OAuth round-trip, then sync the portfolio.
  useEffect(() => {
    const params = new URLSearchParams(window.location.search)
    if (callbackHandled.current || (!params.has('request_token') && !params.has('zerodha_state'))) {
      return
    }
    callbackHandled.current = true

    const token = params.get('request_token')
    const correlation = params.get('zerodha_state')
    const expected = sessionStorage.getItem('zerodha-correlation')
    sessionStorage.removeItem('zerodha-correlation')
    const status = params.get('status')
    ;['request_token', 'zerodha_state', 'zerodha_origin', 'status', 'action'].forEach(key =>
      params.delete(key),
    )
    const query = params.toString()
    window.history.replaceState(
      window.history.state,
      '',
      `${window.location.pathname}${query ? `?${query}` : ''}${window.location.hash}`,
    )

    if (
      !expected ||
      !correlation ||
      correlation !== expected ||
      !token ||
      (status && status !== 'success')
    ) {
      setImportState({
        state: 'error',
        action: 'zerodha',
        message: 'Zerodha connection could not be verified. Please connect again.',
        summary: null,
      })
      return
    }

    setImportState({
      state: 'parsing',
      action: 'zerodha',
      message: 'Syncing your Zerodha portfolio…',
      summary: null,
    })
    zerodhaApi
      .syncZerodhaPortfolio(token)
      .then(async result => {
        await refreshData()
        const summary = `${result.equitiesCount} equities, ${result.mutualFundsCount} funds`
        setImportState({ state: 'success', action: 'zerodha', message: null, summary })
        toast(`Zerodha synced: ${summary}`, 'success')
      })
      .catch(syncError => {
        const httpStatus = syncError.response?.status
        setImportState({
          state: 'error',
          action: 'zerodha',
          message: syncError.response?.data?.error || 'Zerodha sync failed. Please connect again.',
          summary: null,
          needsCredentials: httpStatus === 401 || httpStatus === 422 || httpStatus === 503,
        })
      })
  }, [refreshData, toast])

  // Credential status decides whether Sync Zerodha opens the OAuth flow or the
  // guided credentials setup (GET /zerodha/credentials, design.md §11.4).
  useEffect(() => {
    if (isDemo) return undefined
    let active = true
    zerodhaApi
      .getZerodhaCredentials()
      .then(status => {
        if (active) setZerodhaCreds(current => ({ ...current, status }))
      })
      .catch(() => {
        // Unknown status: Sync opens the setup guide rather than failing with 503.
      })
    return () => {
      active = false
    }
  }, [isDemo])

  const list = profile?.investments || []
  const totals = groupTotals(list)
  const liquidValue = groupTotals(
    list.filter(holding => (holding.categories || []).includes('LIQUID')),
  ).current
  const lockedValue = Math.max(totals.current - liquidValue, 0)
  const liquidPercent = totals.current > 0 ? (liquidValue / totals.current) * 100 : 0
  const lockedPercent = totals.current > 0 ? (lockedValue / totals.current) * 100 : 0
  const pnlTone = totals.amount > 0 ? 'positive' : totals.amount < 0 ? 'negative' : 'neutral'
  const pnlClass =
    pnlTone === 'positive' ? 'text-gain' : pnlTone === 'negative' ? 'text-loss' : 'text-neutral'
  const hasCasInvestments = list.some(holding => holding.source === 'CAS_IMPORT')
  const hasPortfolio = list.length > 0

  const term = search.trim().toLowerCase()
  const filtered = list.filter(holding => {
    if (typeGroupKey) {
      const group = GROUP_BY_TYPE.get(holding.investmentType)
      const key = group ? group.key : 'OTHER'
      if (key !== typeGroupKey) return false
    }
    if (categoryFilter && !(holding.categories || []).includes(categoryFilter)) return false
    if (sourceFilter && (holding.source || 'MANUAL') !== sourceFilter) return false
    if (term && !(holding.name || '').toLowerCase().includes(term)) return false
    return true
  })
  const ordered =
    sortBy === 'default'
      ? filtered
      : filtered
          .slice()
          .sort((first, second) => compareHoldings(first, second, sortBy, sortDirection))
  const groups = groupHoldings(ordered)
  const isFiltering = Boolean(term || typeGroupKey || categoryFilter || sourceFilter)
  const filteredCurrent = groupTotals(filtered).current

  const metaText = !hasPortfolio
    ? 'Add or import holdings to start tracking your portfolio.'
    : isFiltering
      ? `Showing ${filtered.length} of ${list.length} holdings · ${formatINR(filteredCurrent)} filtered value`
      : `${list.length} ${list.length === 1 ? 'holding' : 'holdings'} · ${formatINR(totals.current)} current value`

  const zerodhaBusy =
    (importState.state === 'connecting' || importState.state === 'parsing') &&
    importState.action === 'zerodha'
  const casBusy =
    (importState.state === 'uploading' || importState.state === 'parsing') &&
    importState.action === 'cas'

  const selectCategory = value => {
    setCategoryFilter(value)
    const next = new URLSearchParams(searchParams)
    if (value) next.set('filter', value)
    else next.delete('filter')
    setSearchParams(next, { replace: true })
  }

  const clearFilters = () => {
    setSearch('')
    setSearchOpen(false)
    setTypeGroupKey('')
    setCategoryFilter('')
    setSourceFilter('')
    setSortBy('default')
    setSortDirection('desc')
    setOpenTray(null)
    if (searchParams.has('filter')) setSearchParams({}, { replace: true })
  }

  const openMobileSearch = () => {
    setOpenTray(null)
    setSearchOpen(true)
  }

  const toggleTray = tray => {
    setOpenTray(current => (current === tray ? null : tray))
  }

  const closeSearch = () => {
    setSearchOpen(false)
    setSearch('')
  }

  const handleSortChange = event => {
    const next = event.target.value
    setSortBy(next)
    setSortDirection(next === 'name' ? 'asc' : 'desc')
  }

  const toggleDirection = () => {
    setSortDirection(current => (current === 'asc' ? 'desc' : 'asc'))
  }

  const connectZerodha = async () => {
    setImportState({
      state: 'connecting',
      action: 'zerodha',
      message: 'Connecting to Zerodha…',
      summary: null,
    })
    try {
      const { loginUrl } = await zerodhaApi.getZerodhaLoginUrl()
      const url = new URL(loginUrl)
      if (url.protocol !== 'https:' || !['kite.trade', 'kite.zerodha.com'].includes(url.hostname)) {
        throw new Error('Invalid Zerodha login URL')
      }
      const correlation = crypto.randomUUID()
      sessionStorage.setItem('zerodha-correlation', correlation)
      url.searchParams.set(
        'redirect_params',
        new URLSearchParams({
          zerodha_state: correlation,
          zerodha_origin: window.location.origin,
        }).toString(),
      )
      window.location.assign(url.toString())
    } catch (connectError) {
      sessionStorage.removeItem('zerodha-correlation')
      const status = connectError.response?.status
      setImportState({
        state: 'error',
        action: 'zerodha',
        message:
          connectError.response?.data?.error ||
          connectError.message ||
          'Could not connect to Zerodha.',
        summary: null,
        needsCredentials: status === 401 || status === 422 || status === 503,
      })
    }
  }

  /**
   * Without per-user credentials the login-url endpoint answers 503, so open
   * the guided setup first and sync as soon as the keys are saved.
   */
  const handleSyncZerodha = () => {
    if (!zerodhaCreds.status?.configured) {
      setZerodhaCreds(current => ({
        ...current,
        modalOpen: true,
        pendingSyncAfterSave: true,
        guideOnly: false,
      }))
      return
    }
    connectZerodha()
  }

  const openZerodhaSetup = () =>
    setZerodhaCreds(current => ({
      ...current,
      modalOpen: true,
      pendingSyncAfterSave: false,
      guideOnly: true,
    }))

  const closeZerodhaModal = () =>
    setZerodhaCreds(current => ({
      ...current,
      modalOpen: false,
      pendingSyncAfterSave: false,
      guideOnly: false,
    }))

  const configureZerodhaAfterError = () =>
    setZerodhaCreds(current => ({
      ...current,
      modalOpen: true,
      pendingSyncAfterSave: true,
      guideOnly: false,
    }))

  const handleZerodhaSaved = nextStatus => {
    const { pendingSyncAfterSave } = zerodhaCreds
    setZerodhaCreds(current => ({
      ...current,
      status: nextStatus,
      modalOpen: false,
      pendingSyncAfterSave: false,
      guideOnly: false,
    }))
    toast('Zerodha credentials saved', 'success')
    if (pendingSyncAfterSave) connectZerodha()
  }

  const openCasImport = file => {
    setCasFile(file || null)
    setCasOpen(true)
  }

  const closeCas = () => {
    setCasOpen(false)
    setCasFile(null)
  }

  const handleCasStatus = status => {
    setImportState({
      state: status.state,
      action: 'cas',
      message: status.message || null,
      summary: status.summary || null,
    })
  }

  const retryImport = () => {
    if (importState.action === 'zerodha') {
      handleSyncZerodha()
      return
    }
    if (importState.action === 'cas') {
      openCasImport(casFile)
      return
    }
    setImportState(IDLE_IMPORT)
  }

  const handleRefreshNav = async () => {
    setRefreshing(true)
    try {
      const result = await profileApi.refreshNav()
      await refreshData()
      toast(result.message || 'NAV refreshed', 'success')
    } catch (refreshError) {
      toast(refreshError.response?.data?.error || 'Could not refresh NAV', 'error')
    } finally {
      setRefreshing(false)
    }
  }

  const openAdd = () => setFormState({ open: true, initial: null, submitting: false, error: null })
  const openEdit = holding =>
    setFormState({ open: true, initial: holding, submitting: false, error: null })
  const closeForm = () =>
    setFormState({ open: false, initial: null, submitting: false, error: null })

  const handleFormSubmit = async payload => {
    const { initial } = formState
    setFormState(current => ({ ...current, submitting: true, error: null }))
    try {
      if (initial) {
        // Merge onto the existing entry so import-managed fields are preserved.
        await profileApi.updateInvestment(initial.id, { ...initial, ...payload })
      } else {
        await profileApi.addInvestment(payload)
      }
      await refreshData()
      toast(initial ? 'Investment updated' : 'Investment added', 'success')
      setFormState({ open: false, initial: null, submitting: false, error: null })
    } catch (saveError) {
      setFormState(current => ({
        ...current,
        submitting: false,
        error:
          saveError.response?.data?.error || 'Could not save this investment. Please try again.',
      }))
    }
  }

  const askDelete = holding => setConfirm({ open: true, holding, busy: false })
  const cancelDelete = () => setConfirm({ open: false, holding: null, busy: false })

  const confirmDelete = async () => {
    const { holding } = confirm
    if (!holding) return
    setConfirm(current => ({ ...current, busy: true }))
    try {
      await profileApi.deleteInvestment(holding.id)
      await refreshData()
      toast('Investment deleted', 'success')
      setConfirm({ open: false, holding: null, busy: false })
    } catch {
      toast('Could not delete this investment', 'error')
      setConfirm(current => ({ ...current, busy: false }))
    }
  }

  const openHistory = holding => setHistory({ open: true, holding })
  const closeHistory = () => setHistory({ open: false, holding: null })

  if (loading) {
    return (
      <div className="investments-page" aria-busy="true">
        <div className="page-header">
          <div>
            <Skeleton variant="title" />
          </div>
        </div>
        <div className="investments-metrics">
          {SKELETON_KEYS.map(key => (
            <div className="metric-card" key={key}>
              <Skeleton variant="text" />
              <Skeleton variant="title" />
            </div>
          ))}
        </div>
        <div className="investments-skeleton-groups">
          {GROUP_SKELETON_KEYS.map(key => (
            <Skeleton variant="card" key={key} />
          ))}
        </div>
      </div>
    )
  }

  if (error && !profile) {
    return (
      <div className="investments-page">
        <ErrorState
          title="Could not load your portfolio"
          message="We couldn't load your investments. Check your connection and try again."
          onRetry={reload}
        />
      </div>
    )
  }

  const showImportStrip = importState.state !== 'idle'
  const activeSortLabel = SORT_OPTIONS.find(option => option.value === sortBy)?.label
  const activeTypeLabel = GROUP_DEFS.find(group => group.key === typeGroupKey)?.label || ''
  const activeCategoryLabel = categoryFilter ? humanizeCategory(categoryFilter) : ''
  const directionLabel =
    sortBy === 'default'
      ? 'Sort direction'
      : `Sort ${sortDirection === 'asc' ? 'ascending' : 'descending'} by ${activeSortLabel}`

  const selectSortBy = next => {
    setSortBy(next)
    setSortDirection(next === 'name' ? 'asc' : 'desc')
  }

  const searchControl =
    isMobile && !searchOpen ? (
      <Button
        variant="secondary"
        iconOnly
        className="investments-search__toggle"
        aria-label="Search holdings"
        onClick={openMobileSearch}
      >
        <SearchIcon />
      </Button>
    ) : (
      <div className="investments-search">
        <span className="investments-search__icon" aria-hidden="true">
          <SearchIcon />
        </span>
        <label className="investments-search__field">
          <span className="sr-only">Search holdings by name</span>
          <input
            ref={searchInputRef}
            type="search"
            className="investments-search__input"
            placeholder="Search holdings by name"
            value={search}
            onChange={event => setSearch(event.target.value)}
          />
        </label>
        {isMobile ? (
          <button
            type="button"
            className="investments-search__close"
            aria-label="Close search"
            onClick={closeSearch}
          >
            ✕
          </button>
        ) : null}
      </div>
    )

  const typeChipRow = (
    <FilterChipRow label="Filter by asset type">
      <FilterChip active={!typeGroupKey} onClick={() => setTypeGroupKey('')}>
        All types
      </FilterChip>
      {GROUP_DEFS.map(group => (
        <FilterChip
          key={group.key}
          active={typeGroupKey === group.key}
          onClick={() => setTypeGroupKey(group.key)}
        >
          {group.label}
        </FilterChip>
      ))}
    </FilterChipRow>
  )

  const categoryChipRow = (
    <FilterChipRow label="Filter by category">
      <FilterChip active={!categoryFilter} onClick={() => selectCategory('')}>
        All categories
      </FilterChip>
      {CATEGORY_FILTERS.map(category => (
        <FilterChip
          key={category}
          active={categoryFilter === category}
          onClick={() => selectCategory(category)}
        >
          {humanizeCategory(category)}
        </FilterChip>
      ))}
    </FilterChipRow>
  )

  const trayConfigs = {
    type: {
      title: 'Asset type',
      regionLabel: 'Filter by asset type',
      canReset: Boolean(typeGroupKey),
      onReset: () => setTypeGroupKey(''),
      content: typeChipRow,
    },
    category: {
      title: 'Category',
      regionLabel: 'Filter by category',
      canReset: Boolean(categoryFilter),
      onReset: () => selectCategory(''),
      content: categoryChipRow,
    },
    sort: {
      title: 'Sort holdings',
      regionLabel: 'Sort holdings',
      canReset: sortBy !== 'default',
      onReset: () => selectSortBy('default'),
      content: (
        <>
          <FilterChipRow label="Sort holdings by">
            {SORT_OPTIONS.map(option => (
              <FilterChip
                key={option.value}
                active={sortBy === option.value}
                onClick={() => selectSortBy(option.value)}
              >
                {option.label}
              </FilterChip>
            ))}
          </FilterChipRow>
          {sortBy !== 'default' ? (
            <div className="investments-tray__direction">
              <span className="investments-tray__dir-label">Order</span>
              <SegmentedControl
                options={[
                  { value: 'desc', label: 'Descending ↓' },
                  { value: 'asc', label: 'Ascending ↑' },
                ]}
                value={sortDirection}
                onChange={setSortDirection}
                ariaLabel="Sort direction"
              />
            </div>
          ) : null}
        </>
      ),
    },
  }
  const activeTray = openTray ? trayConfigs[openTray] : null

  return (
    <div className="investments-page">
      <div className="page-header">
        <div>
          <div className="page-title">Investments</div>
          <div className="page-meta">{metaText}</div>
        </div>
        <div className="investment-actions">
          <Button onClick={openAdd}>Add holding</Button>
          <Button
            variant="secondary"
            onClick={handleSyncZerodha}
            loading={zerodhaBusy}
            disabled={zerodhaBusy || isDemo}
            title={isDemo ? 'Disabled in demo mode' : undefined}
          >
            Sync Zerodha
          </Button>
          <Button
            variant="ghost"
            onClick={openZerodhaSetup}
            disabled={isDemo}
            title={isDemo ? 'Disabled in demo mode' : undefined}
          >
            {zerodhaCreds.status?.configured ? 'Zerodha settings' : 'Zerodha setup'}
          </Button>
          <Button
            variant="secondary"
            onClick={() => openCasImport(null)}
            disabled={casBusy || isDemo}
            title={isDemo ? 'Disabled in demo mode' : undefined}
          >
            Import CAS PDF
          </Button>
          {hasCasInvestments ? (
            <Button
              variant="ghost"
              onClick={handleRefreshNav}
              loading={refreshing}
              disabled={refreshing || isDemo}
              title={isDemo ? 'Disabled in demo mode' : undefined}
            >
              Refresh NAV
            </Button>
          ) : null}
        </div>
      </div>

      {isDemo ? (
        <div className="demo-notice" role="note">
          Zerodha sync and CAS PDF import are disabled in demo mode. Manual holdings CRUD is
          enabled.
        </div>
      ) : null}

      {hasPortfolio ? (
        <div className="investments-metrics">
          <MetricCard
            label="Current value"
            value={formatINR(totals.current)}
            hint="Portfolio value today, converted to INR using current FX rates. Mixed-currency totals are a known limitation."
          />
          <MetricCard
            label="Invested"
            value={formatINR(totals.invested)}
            hint="What you put in, summed across every holding and converted to INR."
          />
          <MetricCard
            label="Unrealised P&L"
            value={<span className={pnlClass}>{formatINR(totals.amount)}</span>}
            deltaText={totals.percent == null ? '—' : formatPercent(totals.percent)}
            deltaTone={pnlTone}
            hint="Current value minus invested value, shown in rupees and as a percentage of invested value. Not XIRR."
          />
          <MetricCard
            label="Liquid vs locked"
            value={formatINR(liquidValue)}
            deltaText={`${formatRatio(liquidPercent)} of portfolio is liquid`}
            deltaTone="neutral"
            hint="Liquid holdings carry the LIQUID tag and can be accessed quickly; everything else counts as locked."
          >
            <div className="investments-split">
              <div
                className="investments-split__track"
                role="img"
                aria-label={`Liquid ${formatRatio(liquidPercent)}, locked ${formatRatio(lockedPercent)}`}
              >
                <span
                  className="investments-split__liquid"
                  style={{ width: `${liquidPercent}%` }}
                />
                <span
                  className="investments-split__locked"
                  style={{ width: `${lockedPercent}%` }}
                />
              </div>
              <div className="investments-split__legend">
                <span>
                  <span
                    className="investments-split__dot investments-split__dot--liquid"
                    aria-hidden="true"
                  />
                  Liquid {formatINR(liquidValue)} · {formatRatio(liquidPercent)}
                </span>
                <span>
                  <span
                    className="investments-split__dot investments-split__dot--locked"
                    aria-hidden="true"
                  />
                  Locked {formatINR(lockedValue)} · {formatRatio(lockedPercent)}
                </span>
              </div>
            </div>
          </MetricCard>
        </div>
      ) : null}

      {showImportStrip ? (
        <div className="investments-import">
          <ImportStrip
            state={importState.state}
            action={importState.action}
            message={importState.message}
            summary={importState.summary}
            needsCredentials={Boolean(importState.needsCredentials)}
            onConfigureZerodha={configureZerodhaAfterError}
            showActions={false}
            onRetry={retryImport}
          />
        </div>
      ) : null}

      {hasPortfolio ? (
        <section className="investments-controls" aria-label="Find and filter holdings">
          <div
            className={`investments-controls__top ${
              isMobile && searchOpen ? 'investments-controls__top--searching' : ''
            }`}
          >
            {searchControl}
            <SegmentedControl
              options={SOURCE_OPTIONS}
              value={sourceFilter}
              onChange={setSourceFilter}
              ariaLabel="Filter by source"
              className="investments-source"
            />
          </div>

          {isMobile ? (
            <>
              <div
                className="investments-dims"
                role="group"
                aria-label="Filter and sort dimensions"
              >
                <button
                  type="button"
                  className="investments-dim-pill"
                  data-active={Boolean(typeGroupKey)}
                  aria-expanded={openTray === 'type'}
                  aria-controls="investments-tray-type"
                  onClick={() => toggleTray('type')}
                >
                  <span className="investments-dim-pill__label">
                    {typeGroupKey ? `Type: ${activeTypeLabel}` : 'Type'}
                  </span>
                  <ChevronIcon />
                </button>

                <button
                  type="button"
                  className="investments-dim-pill"
                  data-active={Boolean(categoryFilter)}
                  aria-expanded={openTray === 'category'}
                  aria-controls="investments-tray-category"
                  onClick={() => toggleTray('category')}
                >
                  <span className="investments-dim-pill__label">
                    {categoryFilter ? `Category: ${activeCategoryLabel}` : 'Category'}
                  </span>
                  <ChevronIcon />
                </button>

                <button
                  type="button"
                  className="investments-dim-pill"
                  data-active={sortBy !== 'default'}
                  aria-expanded={openTray === 'sort'}
                  aria-controls="investments-tray-sort"
                  onClick={() => toggleTray('sort')}
                >
                  <span className="investments-dim-pill__label">
                    {sortBy !== 'default' ? `Sort: ${activeSortLabel}` : 'Sort'}
                  </span>
                  <ChevronIcon />
                </button>

                <button
                  type="button"
                  className="investments-sort__direction"
                  aria-label={directionLabel}
                  onClick={toggleDirection}
                  disabled={sortBy === 'default'}
                >
                  <span aria-hidden="true">{sortDirection === 'asc' ? '↑' : '↓'}</span>
                </button>
              </div>

              {activeTray ? (
                <div
                  id={`investments-tray-${openTray}`}
                  className="investments-tray"
                  role="region"
                  aria-label={activeTray.regionLabel}
                >
                  <div className="investments-tray__header">
                    <span className="investments-tray__title">{activeTray.title}</span>
                    <div className="investments-tray__actions">
                      {activeTray.canReset ? (
                        <button
                          type="button"
                          className="investments-tray__action"
                          onClick={activeTray.onReset}
                        >
                          Reset
                        </button>
                      ) : null}
                      <button
                        type="button"
                        className="investments-tray__action investments-tray__action--done"
                        onClick={() => setOpenTray(null)}
                      >
                        Done
                      </button>
                    </div>
                  </div>
                  {activeTray.content}
                </div>
              ) : null}
            </>
          ) : (
            <>
              <div className="investments-controls__row">
                <span className="investments-controls__caption">Type</span>
                <div className="investments-controls__chips">{typeChipRow}</div>
              </div>

              <div className="investments-controls__row">
                <span className="investments-controls__caption">Category</span>
                <div className="investments-controls__chips">{categoryChipRow}</div>
                <div className="investments-sort">
                  <label className="investments-sort__label" htmlFor="investments-sort">
                    Sort
                  </label>
                  <select
                    id="investments-sort"
                    className="investments-sort__select"
                    value={sortBy}
                    onChange={handleSortChange}
                  >
                    {SORT_OPTIONS.map(option => (
                      <option key={option.value} value={option.value}>
                        {option.label}
                      </option>
                    ))}
                  </select>
                  <button
                    type="button"
                    className="investments-sort__direction"
                    aria-label={directionLabel}
                    onClick={toggleDirection}
                    disabled={sortBy === 'default'}
                  >
                    <span aria-hidden="true">{sortDirection === 'asc' ? '↑' : '↓'}</span>
                  </button>
                </div>
              </div>
            </>
          )}
        </section>
      ) : null}

      {!hasPortfolio ? (
        <div className="investments-empty">
          <EmptyState
            icon="◇"
            title="No investments yet"
            description="Add holdings by hand, sync Zerodha, or import your CAS PDF to start tracking your portfolio."
            action={
              <div className="investments-empty__actions">
                <Button onClick={openAdd}>Add holding</Button>
                <Button
                  variant="secondary"
                  onClick={handleSyncZerodha}
                  loading={zerodhaBusy}
                  disabled={zerodhaBusy || isDemo}
                  title={isDemo ? 'Disabled in demo mode' : undefined}
                >
                  Sync Zerodha
                </Button>
                <Button
                  variant="secondary"
                  onClick={() => openCasImport(null)}
                  disabled={isDemo}
                  title={isDemo ? 'Disabled in demo mode' : undefined}
                >
                  Import CAS PDF
                </Button>
              </div>
            }
          />
        </div>
      ) : groups.length === 0 ? (
        <div className="investments-empty">
          <EmptyState
            icon="⌕"
            title="No holdings match"
            description="Try a different search or clear the filters to see your whole portfolio."
            action={<Button onClick={clearFilters}>Clear filters</Button>}
          />
        </div>
      ) : (
        <div className="investments-groups">
          {groups.map((group, index) => (
            <HoldingGroup
              key={group.key}
              type={group.key}
              holdings={group.holdings}
              defaultOpen={index === 0}
              onHistory={openHistory}
              onEdit={openEdit}
              onDelete={askDelete}
            />
          ))}
        </div>
      )}

      <InvestmentFormModal
        open={formState.open}
        initial={formState.initial}
        onClose={closeForm}
        onSubmit={handleFormSubmit}
        submitting={formState.submitting}
        error={formState.error}
      />

      <ConfirmDialog
        open={confirm.open}
        title="Delete investment?"
        message={
          confirm.holding ? `Delete ${confirm.holding.name}? This can't be undone.` : undefined
        }
        confirmLabel="Delete"
        destructive
        busy={confirm.busy}
        onConfirm={confirmDelete}
        onCancel={cancelDelete}
      />

      <TransactionHistoryModal
        open={history.open}
        investment={history.holding}
        onClose={closeHistory}
      />

      <ZerodhaCredentialsModal
        open={zerodhaCreds.modalOpen}
        onClose={closeZerodhaModal}
        onSaved={handleZerodhaSaved}
        initialConfigured={Boolean(zerodhaCreds.status?.configured)}
        showGuideByDefault={zerodhaCreds.guideOnly || !zerodhaCreds.status?.configured}
        submitLabel={zerodhaCreds.pendingSyncAfterSave ? 'Save & Sync Zerodha' : undefined}
        introMessage={
          zerodhaCreds.pendingSyncAfterSave
            ? 'Set up your free Kite Personal API Key & Secret once to enable Zerodha portfolio sync.'
            : undefined
        }
      />

      <CasDropZone
        open={casOpen}
        initialFile={casFile}
        onClose={closeCas}
        onImported={refreshData}
        onStatus={handleCasStatus}
      />
    </div>
  )
}
