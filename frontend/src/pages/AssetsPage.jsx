import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import {
  MetricCard,
  AssetFormModal,
  Table,
  SegmentedControl,
  Badge,
  ConfirmDialog,
  EmptyState,
  ErrorState,
  Skeleton,
  Button,
} from '../components'
import { useProfile } from '../hooks/useProfile'
import { useDashboard } from '../hooks/useDashboard'
import * as profileApi from '../services/profile'
import { formatINR, formatPercent } from '../utils/formatCurrency'
import useIsMobile from '../hooks/useIsMobile'
import MobileAccordionRow from '../components/common/MobileAccordionRow'
import './AssetsPage.css'

const TABS = [
  { value: 'assets', label: 'Assets' },
  { value: 'liabilities', label: 'Liabilities' },
]

function typeBadge(type) {
  const tones = {
    REAL_ESTATE: 'real-estate',
    VEHICLE: 'default',
    JEWELRY: 'warning',
    GOLD: 'equity',
    OTHER: 'default',
  }
  return tones[type] || 'default'
}

function assetTypeLabel(type) {
  return (type || 'OTHER').replace(/_/g, ' ')
}

function assetValue(asset) {
  return asset.currentValueINR ?? asset.currentValue ?? 0
}

/**
 * /assets (design.md §11.5) — physical assets: KPIs, optional equity-vs-debt
 * panel, and the assets table. The Assets|Liabilities segmented control
 * navigates between /assets and /liabilities.
 */
export default function AssetsPage() {
  const navigate = useNavigate()
  const isMobile = useIsMobile()
  const { profile, loading, error, reload } = useProfile()
  const { summary } = useDashboard()

  const [formOpen, setFormOpen] = useState(false)
  const [editing, setEditing] = useState(null)
  const [saving, setSaving] = useState(false)
  const [saveError, setSaveError] = useState(null)
  const [deleting, setDeleting] = useState(null)
  const [deleteBusy, setDeleteBusy] = useState(false)

  const list = profile?.assets || []
  const liabilities = profile?.liabilities || []
  const homeLoan = liabilities.find(liability => liability.type === 'HOME_LOAN')
  const realEstateAssets = list.filter(asset => asset.type === 'REAL_ESTATE')
  const showEquityPanel = realEstateAssets.length > 0 && Boolean(homeLoan)

  /* KPIs come from the dashboard summary (design.md §10) so coverage is
   * gross-assets ÷ liabilities, never physical assets ÷ liabilities. */
  const totalAssets = summary?.totalAssets ?? 0
  const totalLiabilities = summary?.totalLiabilities ?? 0
  const totalAssetValue =
    summary?.totalAssetValue ?? list.reduce((sum, asset) => sum + assetValue(asset), 0)
  const coverage = totalLiabilities > 0 ? `${(totalAssets / totalLiabilities).toFixed(1)}×` : '—'

  const openAdd = () => {
    setEditing(null)
    setSaveError(null)
    setFormOpen(true)
  }

  const openEdit = asset => {
    setEditing(asset)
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
      if (editing) await profileApi.updateAsset(editing.id, payload)
      else await profileApi.addAsset(payload)
      await reload()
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
      await profileApi.deleteAsset(deleting.id)
      await reload()
      setDeleting(null)
    } catch {
      // Keep the dialog open so the person can retry or cancel.
    } finally {
      setDeleteBusy(false)
    }
  }

  const realEstateValue = realEstateAssets.reduce((sum, asset) => sum + assetValue(asset), 0)
  const homeEquity = realEstateValue - (homeLoan?.outstandingAmount ?? 0)

  const renderAppreciation = (current, acquired) => {
    const gain = current - acquired
    const pct = acquired > 0 ? formatPercent((gain / acquired) * 100) : '—'
    return (
      <span className={gain >= 0 ? 'text-gain' : 'text-loss'}>
        {formatINR(gain)} · {pct}
      </span>
    )
  }

  const columns = [
    {
      key: 'name',
      header: 'Name',
      render: asset => (
        <>
          <span style={{ fontWeight: 600 }}>{asset.name}</span>
          <Badge className="assets-type-badge" variant={typeBadge(asset.type)}>
            {assetTypeLabel(asset.type)}
          </Badge>
        </>
      ),
    },
    {
      key: 'acquisition',
      header: 'Acquisition cost',
      align: 'right',
      render: asset => formatINR(asset.acquisitionCost),
    },
    {
      key: 'current',
      header: 'Current value',
      align: 'right',
      render: asset => formatINR(assetValue(asset)),
    },
    {
      key: 'appreciation',
      header: 'Appreciation',
      align: 'right',
      render: asset => renderAppreciation(assetValue(asset), asset.acquisitionCost ?? 0),
    },
    {
      key: 'actions',
      header: '',
      align: 'right',
      render: asset => (
        <div className="actions-cell">
          <Button
            variant="ghost"
            size="sm"
            onClick={() => openEdit(asset)}
            aria-label={`Edit ${asset.name}`}
          >
            Edit
          </Button>
          <Button
            variant="danger"
            size="sm"
            onClick={() => setDeleting(asset)}
            aria-label={`Delete ${asset.name}`}
          >
            Delete
          </Button>
        </div>
      ),
    },
  ]

  if (loading) {
    return (
      <div className="assets-kpis" aria-busy="true" aria-live="polite">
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
      <header className="assets-header">
        <div>
          <h1 className="page-title">Assets &amp; Property</h1>
          <p className="page-meta">
            {list.length} {list.length === 1 ? 'asset' : 'assets'} tracked
          </p>
        </div>
        <div className="assets-header-actions">
          <SegmentedControl
            options={TABS}
            value="assets"
            onChange={value => navigate(value === 'assets' ? '/assets' : '/liabilities')}
            ariaLabel="Switch between assets and liabilities"
          />
          <Button onClick={openAdd}>Add asset</Button>
        </div>
      </header>

      <div className="assets-kpis">
        <MetricCard
          label="Physical assets"
          value={formatINR(totalAssetValue)}
          hint="Current value of tracked physical assets, excluding investments."
        />
        <MetricCard
          label="Liabilities"
          value={formatINR(totalLiabilities)}
          hint="Outstanding balance across every tracked loan."
        />
        <MetricCard
          label="Coverage"
          value={coverage}
          hint="Gross assets divided by total liabilities."
        />
      </div>

      {showEquityPanel && (
        <section className="equity-panel" aria-label="Equity versus debt">
          <h2 className="equity-panel__title">Equity versus debt</h2>
          <dl className="equity-panel__stats">
            <div>
              <dt>Property value</dt>
              <dd>{formatINR(realEstateValue)}</dd>
            </div>
            <div>
              <dt>Home equity</dt>
              <dd className={homeEquity >= 0 ? 'text-gain' : 'text-loss'}>
                {formatINR(homeEquity)}
              </dd>
            </div>
            <div>
              <dt>Outstanding home loan</dt>
              <dd className="text-loss">{formatINR(homeLoan?.outstandingAmount ?? 0)}</dd>
            </div>
          </dl>
        </section>
      )}

      {isMobile ? (
        <div className="accordion-list">
          {list.map(asset => {
            const current = assetValue(asset)
            return (
              <MobileAccordionRow
                key={asset.id}
                summaryLeft={
                  <>
                    <span style={{ fontWeight: 600 }}>{asset.name}</span>
                    <Badge variant={typeBadge(asset.type)}>{assetTypeLabel(asset.type)}</Badge>
                  </>
                }
                summaryRight={<span>{formatINR(current)}</span>}
                actions={
                  <>
                    <Button variant="ghost" size="sm" onClick={() => openEdit(asset)}>
                      Edit
                    </Button>
                    <Button variant="danger" size="sm" onClick={() => setDeleting(asset)}>
                      Delete
                    </Button>
                  </>
                }
              >
                <span className="accordion-detail-label">Acquisition cost</span>
                <span>{formatINR(asset.acquisitionCost)}</span>

                <span className="accordion-detail-label">Current value</span>
                <span>{formatINR(current)}</span>

                <span className="accordion-detail-label">Appreciation</span>
                <span>{renderAppreciation(current, asset.acquisitionCost ?? 0)}</span>
              </MobileAccordionRow>
            )
          })}
        </div>
      ) : (
        <Table
          columns={columns}
          rows={list}
          empty={
            <EmptyState
              icon="🏠"
              title="No assets yet"
              description="Add real estate, vehicles, jewelry, gold, and other physical assets."
              action={<Button onClick={openAdd}>Add asset</Button>}
            />
          }
        />
      )}

      <AssetFormModal
        open={formOpen}
        initial={editing}
        onClose={closeForm}
        onSubmit={save}
        submitting={saving}
        error={saveError}
      />

      <ConfirmDialog
        open={Boolean(deleting)}
        title={`Delete ${deleting?.name ?? 'asset'}?`}
        message="This removes the asset from your profile permanently."
        confirmLabel="Delete"
        destructive
        busy={deleteBusy}
        onConfirm={confirmDelete}
        onCancel={() => setDeleting(null)}
      />
    </>
  )
}
