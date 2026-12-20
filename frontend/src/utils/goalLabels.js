/*
 * Goal display vocabulary (Issue #34, design.md §3.3 / §9.1).
 * Shared by GoalsPage and the Dashboard goals card so category and status
 * badges render identically everywhere. Tones map to the semantic Badge
 * variants in App.css (design.md §9.1).
 */

/** All GoalCategory enum values, in a sensible picker order. */
export const GOAL_CATEGORIES = [
  { value: 'EMERGENCY', label: 'Emergency' },
  { value: 'EDUCATION', label: 'Education' },
  { value: 'WEDDING', label: 'Wedding' },
  { value: 'HOME', label: 'Home' },
  { value: 'CAR', label: 'Car' },
  { value: 'VACATION', label: 'Vacation' },
  { value: 'RETIREMENT', label: 'Retirement' },
  { value: 'CUSTOM', label: 'Custom' },
]

export const GOAL_CATEGORY_LABELS = Object.fromEntries(
  GOAL_CATEGORIES.map(category => [category.value, category.label]),
)

/** Category → Badge variant (design.md §9.1 semantic tones). */
export const GOAL_CATEGORY_VARIANTS = {
  EMERGENCY: 'warning',
  EDUCATION: 'info',
  WEDDING: 'accent',
  HOME: 'positive',
  CAR: 'info',
  VACATION: 'info',
  RETIREMENT: 'accent',
  CUSTOM: 'default',
}

export const GOAL_STATUS_LABELS = {
  ON_TRACK: 'On track',
  BEHIND: 'Behind',
  COMPLETED: 'Completed',
}

/** Status → Badge variant. On-track and completed read as progress, behind as caution. */
export const GOAL_STATUS_VARIANTS = {
  ON_TRACK: 'positive',
  BEHIND: 'warning',
  COMPLETED: 'positive',
}

export function goalCategoryLabel(category) {
  return GOAL_CATEGORY_LABELS[category] || category || 'Custom'
}

export function goalCategoryVariant(category) {
  return GOAL_CATEGORY_VARIANTS[category] || 'default'
}

export function goalStatusLabel(status) {
  return GOAL_STATUS_LABELS[status] || status || '—'
}

export function goalStatusVariant(status) {
  return GOAL_STATUS_VARIANTS[status] || 'default'
}

/** Funding-mode → display label (Issue #37, design.md §4.1). */
export const GOAL_FUNDING_MODE_LABELS = {
  MANUAL_LINKS: 'Pinned',
  AUTO_ASSIGNED: 'Auto-assigned',
  MIXED: 'Mixed',
  MANUAL_FALLBACK: 'Manual fallback',
}

export function goalFundingModeLabel(mode) {
  return GOAL_FUNDING_MODE_LABELS[mode] || ''
}
