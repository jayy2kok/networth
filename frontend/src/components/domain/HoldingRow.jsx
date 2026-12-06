import { useId, useState } from 'react'
import Badge from '../ui/Badge'
import Button from '../ui/Button'
import useIsMobile from '../../hooks/useIsMobile'
import { formatINR, formatPercent } from '../../utils/formatCurrency'
import { holdingPnl, pnlTone } from './holdingMath'
import './domain.css'

const SOURCE_LABELS = { MANUAL: 'MANUAL', CAS_IMPORT: 'CAS', ZERODHA: 'ZERODHA' }
const SOURCE_VARIANTS = { MANUAL: 'default', CAS_IMPORT: 'info', ZERODHA: 'accent' }
const CATEGORY_VARIANTS = {
  DOMESTIC: 'default',
  INTERNATIONAL: 'info',
  LIQUID: 'info',
  METALS: 'warning',
}

function fundDetail(holding) {
  const parts = []
  if (holding.units != null) parts.push(`${Number(holding.units).toFixed(3)} units`)
  if (holding.latestNav != null) parts.push(`NAV ₹${Number(holding.latestNav).toFixed(4)}`)
  return parts.join(' · ')
}

function CategoryTags({ holding }) {
  const categories = holding.categories || []
  if (categories.length === 0) return null
  return (
    <span className="holding-row__tags">
      {categories.map(category => (
        <Badge key={category} variant={CATEGORY_VARIANTS[category] || 'default'}>
          {category}
        </Badge>
      ))}
    </span>
  )
}

function SourceAndTags({ holding, showCategories = true }) {
  const source = holding.source || 'MANUAL'
  return (
    <span className="holding-row__meta">
      <Badge variant={SOURCE_VARIANTS[source] || 'default'}>
        {SOURCE_LABELS[source] || source}
      </Badge>
      {showCategories ? <CategoryTags holding={holding} /> : null}
    </span>
  )
}

function RowActions({ holding, isFund, size, onHistory, onEdit, onDelete }) {
  const name = holding.name || 'this holding'
  return (
    <div className="holding-row__actions">
      {onHistory && isFund ? (
        <Button
          type="button"
          size={size}
          variant="ghost"
          onClick={() => onHistory(holding)}
          aria-label={`Transaction history for ${name}`}
        >
          History
        </Button>
      ) : null}
      {onEdit ? (
        <Button
          type="button"
          size={size}
          variant="ghost"
          onClick={() => onEdit(holding)}
          aria-label={`Edit ${name}`}
        >
          Edit
        </Button>
      ) : null}
      {onDelete ? (
        <Button
          type="button"
          size={size}
          variant="ghost"
          onClick={() => onDelete(holding)}
          aria-label={`Delete ${name}`}
        >
          Delete
        </Button>
      ) : null}
    </div>
  )
}

/**
 * HoldingRow — one portfolio holding. Renders a table row on desktop and an
 * expandable card on mobile; the parent passes the variant so the markup always
 * matches its container (design.md §9.2/§11.4).
 */
export default function HoldingRow({ holding, variant, onHistory, onEdit, onDelete }) {
  const autoMobile = useIsMobile()
  const [expanded, setExpanded] = useState(false)
  const detailsId = useId()
  const layout = variant || (autoMobile ? 'card' : 'desktop')

  const pnl = holdingPnl(holding)
  const tone = pnlTone(pnl.amount)
  const percentText = pnl.percent != null ? formatPercent(pnl.percent) : null
  const name = holding.name || 'Untitled holding'
  const isFund =
    holding.units != null || holding.latestNav != null || holding.source === 'CAS_IMPORT'
  const fundLine = fundDetail(holding)

  if (layout === 'card') {
    return (
      <article className="holding-card">
        <button
          type="button"
          className="holding-card__summary"
          aria-expanded={expanded}
          aria-controls={detailsId}
          onClick={() => setExpanded(open => !open)}
        >
          <span className="holding-card__top">
            <span className="holding-row__name">
              <span className="holding-row__title">{name}</span>
              <SourceAndTags holding={holding} />
            </span>
            <span className="holding-card__value">{formatINR(pnl.current)}</span>
          </span>
          <span className="holding-card__badges">
            <span className={`holding-card__pnl is-${tone}`}>
              {formatINR(pnl.amount)}
              {percentText ? ` · ${percentText}` : ''}
            </span>
            <span
              className={`holding-card__chevron${expanded ? ' holding-card__chevron--open' : ''}`}
              aria-hidden="true"
            >
              ▸
            </span>
          </span>
        </button>

        <div id={detailsId} hidden={!expanded}>
          {expanded ? (
            <div className="holding-card__details">
              <div className="holding-card__detail">
                <span className="holding-card__detail-label">Invested</span>
                <span className="holding-card__detail-value">{formatINR(pnl.invested)}</span>
              </div>
              <div className="holding-card__detail">
                <span className="holding-card__detail-label">Unrealised P&amp;L</span>
                <span className={`holding-card__detail-value is-${tone}`}>
                  {formatINR(pnl.amount)}
                  {percentText ? ` · ${percentText}` : ''}
                </span>
              </div>
              {fundLine ? (
                <div className="holding-card__detail holding-card__detail--full">
                  <span className="holding-card__detail-label">Fund detail</span>
                  <span className="holding-card__detail-value holding-row__fund">{fundLine}</span>
                </div>
              ) : null}
              <div className="holding-card__actions">
                <RowActions
                  holding={holding}
                  isFund={isFund}
                  onHistory={onHistory}
                  onEdit={onEdit}
                  onDelete={onDelete}
                />
              </div>
            </div>
          ) : null}
        </div>
      </article>
    )
  }

  return (
    <tr className="holding-row">
      <td>
        <span className="holding-row__name">
          <span className="holding-row__title">{name}</span>
          {/* Desktop keeps tags in their own column (§11.4). */}
          <SourceAndTags holding={holding} showCategories={false} />
          {fundLine ? <span className="holding-row__fund">{fundLine}</span> : null}
        </span>
      </td>
      <td className="holding-row__number">{formatINR(pnl.invested)}</td>
      <td className="holding-row__number">{formatINR(pnl.current)}</td>
      <td className={`holding-row__number holding-row__pnl is-${tone}`}>
        {formatINR(pnl.amount)}
        {percentText ? ` · ${percentText}` : ''}
      </td>
      <td className="holding-row__category">
        {holding.categories?.length ? (
          <CategoryTags holding={holding} />
        ) : (
          <span className="holding-row__category-empty">—</span>
        )}
      </td>
      <td>
        <RowActions
          holding={holding}
          isFund={isFund}
          size="sm"
          onHistory={onHistory}
          onEdit={onEdit}
          onDelete={onDelete}
        />
      </td>
    </tr>
  )
}
