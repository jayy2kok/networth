/**
 * Segmented control — 2–5 mutually exclusive options on an 8 px track with a
 * 6 px active pill (design.md §9.1). Options are strings or { value, label }.
 */
export default function SegmentedControl({ options, value, onChange, ariaLabel, className = '' }) {
  return (
    <div className={`segmented ${className}`} role="group" aria-label={ariaLabel}>
      {options.map(option => {
        const optionValue = typeof option === 'string' ? option : option.value
        const optionLabel = typeof option === 'string' ? option : option.label
        return (
          <button
            key={optionValue}
            type="button"
            className="segmented__option"
            aria-pressed={optionValue === value}
            onClick={() => onChange(optionValue)}
          >
            {optionLabel}
          </button>
        )
      })}
    </div>
  )
}
