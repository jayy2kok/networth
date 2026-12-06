/**
 * Component library barrel (design.md §9.1).
 * Prefer these primitives over ad-hoc markup on new screens.
 */
export { default as Button } from './ui/Button'
export { default as SegmentedControl } from './ui/SegmentedControl'
export { default as FilterChip, FilterChipRow } from './ui/FilterChip'
export { default as Field } from './ui/Field'
export { default as Input } from './ui/Input'
export { default as Select } from './ui/Select'
export { default as DatePicker } from './ui/DatePicker'
export { default as CurrencySelect } from './ui/CurrencySelect'
export { default as Switch } from './ui/Switch'
export { default as Badge } from './ui/Badge'
export { default as Tooltip } from './ui/Tooltip'
export { ToastProvider, useToast } from './ui/Toast'
export { default as Skeleton } from './ui/Skeleton'
export { default as Spinner } from './ui/Spinner'
export { default as EmptyState } from './ui/EmptyState'
export { default as ErrorState } from './ui/ErrorState'
export { default as Table } from './ui/Table'
export { default as ChartShell } from './ui/ChartShell'
export { default as Modal } from './common/Modal'
export { default as ConfirmDialog } from './ui/ConfirmDialog'
