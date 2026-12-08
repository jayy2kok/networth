/**
 * Switch — 44 × 24 px track with a 6 px radius (design.md §9.1).
 * Use for theme and reduced-motion style preferences.
 */
export default function Switch({
  checked = false,
  onChange,
  label,
  id,
  disabled = false,
  className = '',
}) {
  return (
    <label className={`switch ${className}`} htmlFor={id}>
      <input
        id={id}
        type="checkbox"
        role="switch"
        className="switch__input"
        checked={checked}
        onChange={event => onChange?.(event.target.checked)}
        disabled={disabled}
      />
      <span className="switch__track" aria-hidden="true">
        <span className="switch__thumb" />
      </span>
      {label && <span className="switch__label">{label}</span>}
    </label>
  )
}
