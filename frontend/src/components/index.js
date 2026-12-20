/**
 * Component library barrel (design.md §9.1).
 * Prefer these primitives over ad-hoc markup on new screens.
 */
export { default as Button } from './ui/Button'
export {
  DeleteIcon,
  DeleteIconButton,
  EditIcon,
  EditIconButton,
  HistoryIcon,
  HistoryIconButton,
} from './ui/ActionIcons'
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
export { default as ErrorBoundary } from './common/ErrorBoundary'
export { default as ConfirmDialog } from './ui/ConfirmDialog'

/* Domain components (design.md §9.2). */
export { default as MetricCard } from './domain/MetricCard'
export { default as HeroNetWorth } from './domain/HeroNetWorth'
export { default as FireGauge } from './domain/FireGauge'
export { default as FireSavingsPaceCard } from './domain/FireSavingsPaceCard'
export { default as HoldingGroup } from './domain/HoldingGroup'
export { default as HoldingRow } from './domain/HoldingRow'
export { default as InvestmentFormModal } from './domain/InvestmentFormModal'
export { default as AssetFormModal } from './domain/AssetFormModal'
export { default as LiabilityFormModal } from './domain/LiabilityFormModal'
export { default as IncomeFormModal } from './domain/IncomeFormModal'
export { default as ExpenseFormModal } from './domain/ExpenseFormModal'
export { default as GoalFormModal } from './domain/GoalFormModal'
export { default as ImportStrip } from './domain/ImportStrip'
export { default as NewsCard } from './domain/NewsCard'
export { default as McpKeyRow } from './domain/McpKeyRow'
export { default as CreateMcpKeyModal } from './domain/CreateMcpKeyModal'
export { default as ZerodhaCredentialsModal } from './domain/ZerodhaCredentialsModal'
