/**
 * FilterChip — rectangular 6 px chip with a positive-fill active state.
 * Pair with FilterChipRow for a horizontally scrollable group on mobile.
 */
export default function FilterChip({ active = false, onClick, children, className = '', ...rest }) {
  return (
    <button
      type="button"
      className={`filter-chip ${className}`}
      aria-pressed={active}
      onClick={onClick}
      {...rest}
    >
      {children}
    </button>
  )
}

export function FilterChipRow({ children, className = '', label = 'Filters' }) {
  return (
    <div className={`filter-chip-row ${className}`} role="group" aria-label={label}>
      {children}
    </div>
  )
}
