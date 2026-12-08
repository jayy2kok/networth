/**
 * Button — primary, secondary, ghost, danger, success; sm/default; icon-only.
 * Min height 40 px (44 px on touch per design.md §9.1).
 */
export default function Button({
  variant = 'primary',
  size = 'md',
  loading = false,
  iconOnly = false,
  className = '',
  type = 'button',
  disabled = false,
  children,
  ...rest
}) {
  const classes = [
    'btn',
    `btn-${variant}`,
    size === 'sm' ? 'btn-sm' : '',
    iconOnly ? 'btn-icon' : '',
    className,
  ]
    .filter(Boolean)
    .join(' ')

  return (
    <button
      type={type === 'submit' ? 'submit' : 'button'}
      className={classes}
      disabled={disabled || loading}
      {...rest}
    >
      {loading && <span className="spinner" aria-hidden="true" />}
      {children}
    </button>
  )
}
