import Button from './Button'

function SvgIcon({ children }) {
  return (
    <svg
      width="16"
      height="16"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.8"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      focusable="false"
    >
      {children}
    </svg>
  )
}

/** Activity / transaction history icon (counter-clockwise arrow around clock hands). */
export function HistoryIcon() {
  return (
    <SvgIcon>
      <path d="M3 12a9 9 0 1 0 3-6.7L3 8" />
      <path d="M3 3v5h5" />
      <path d="M12 7v5l3 2" />
    </SvgIcon>
  )
}

/** Edit pencil icon. */
export function EditIcon() {
  return (
    <SvgIcon>
      <path d="M16.862 3.487a2.1 2.1 0 0 1 2.97 2.97L7.5 18.79 3 20l1.21-4.5Z" />
      <path d="m14.2 6.15 2.97 2.97" />
    </SvgIcon>
  )
}

/** Delete trash icon. */
export function DeleteIcon() {
  return (
    <SvgIcon>
      <path d="M3 6h18" />
      <path d="M8 6V4a1 1 0 0 1 1-1h6a1 1 0 0 1 1 1v2" />
      <path d="M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6" />
      <path d="M10 11v6" />
      <path d="M14 11v6" />
    </SvgIcon>
  )
}

function ActionIconButton({
  icon,
  label,
  title,
  danger = false,
  loading = false,
  className = '',
  ...rest
}) {
  const classes = [danger ? 'btn-icon--danger' : '', className].filter(Boolean).join(' ')
  return (
    <Button
      type="button"
      variant="ghost"
      size="sm"
      iconOnly
      loading={loading}
      className={classes}
      aria-label={label}
      title={title ?? label}
      {...rest}
    >
      {loading ? null : icon}
    </Button>
  )
}

/** Icon button for opening transaction history. */
export function HistoryIconButton({
  label = 'Transaction history',
  title = 'Transaction history',
  ...rest
}) {
  return <ActionIconButton icon={<HistoryIcon />} label={label} title={title} {...rest} />
}

/** Icon button for editing an item. */
export function EditIconButton({ label = 'Edit', title = 'Edit', ...rest }) {
  return <ActionIconButton icon={<EditIcon />} label={label} title={title} {...rest} />
}

/** Icon button for deleting an item (applies subtle danger hover/focus cue). */
export function DeleteIconButton({ label = 'Delete', title = 'Delete', ...rest }) {
  return <ActionIconButton icon={<DeleteIcon />} label={label} title={title} danger {...rest} />
}
