import Tooltip from './Tooltip'

/**
 * ChartShell — title, definition tooltip, range controls and an
 * empty/insufficient-data state for every chart (design.md §12).
 */
export default function ChartShell({
  title,
  hint,
  tools,
  isEmpty = false,
  emptyText = 'Not enough data yet.',
  children,
  className = '',
}) {
  return (
    <section className={`chart-shell ${className}`}>
      <header className="chart-shell__header">
        <h3 className="chart-shell__title">
          {title}
          {hint && <Tooltip text={hint} label={`About ${title}`} />}
        </h3>
        {tools && <div className="chart-shell__tools">{tools}</div>}
      </header>
      <div className="chart-shell__body">
        {isEmpty ? <div className="chart-shell__empty">{emptyText}</div> : children}
      </div>
    </section>
  )
}
