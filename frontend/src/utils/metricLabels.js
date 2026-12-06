/*
 * Metric dictionary (design.md §10).
 * Plain-English labels and tooltip hints for metrics the API already returns.
 * Keep this list to displayed metrics — do not invent new fields.
 */
const METRICS = {
  netWorth: {
    label: 'Net worth',
    hint: 'Gross assets minus total liabilities.',
  },
  totalAssets: {
    label: 'Gross assets',
    hint: 'Physical assets plus investments, before subtracting liabilities.',
  },
  totalMonthlyEmi: {
    label: 'Monthly EMI',
    hint: 'Sum of every liability’s monthly EMI.',
  },
  savingsRate: {
    label: 'Savings rate',
    hint: 'Share of income kept after expenses. SAVINGS-category expenses are excluded from the expense total.',
  },
  liquidAssets: {
    label: 'Total liquidity',
    hint: 'Investments tagged LIQUID that can be sold quickly.',
  },
  runway: {
    label: 'Runway',
    hint: 'Liquid assets divided by monthly NEED expenses.',
  },
  emergencyFund: {
    label: 'Emergency fund',
    hint: 'Six months of NEED expenses measured against liquid assets.',
  },
  fireAmount: {
    label: 'FIRE target',
    hint: '25 × annual non-SAVINGS expenses.',
  },
  fireDiff: {
    label: 'Still need',
    hint: 'FIRE target minus current net worth.',
  },
  fireProgress: {
    label: 'FIRE achieved',
    hint: 'Net worth as a share of the FIRE target.',
  },
  yearsToFire: {
    label: 'Years to FIRE',
    hint: 'Projected years until net worth reaches the FIRE target.',
  },
  yearsToRetirement: {
    label: 'Years to retirement',
    hint: 'Retirement age minus current age.',
  },
}

/** Display label for a metric key; falls back to `fallback` or the key. */
export function metricLabel(key, fallback) {
  return METRICS[key]?.label ?? fallback ?? key
}

/** Definition tooltip text for a metric key; empty string when unknown. */
export function metricHint(key) {
  return METRICS[key]?.hint ?? ''
}
