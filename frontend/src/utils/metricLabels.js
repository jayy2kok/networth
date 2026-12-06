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
  totalLiabilities: {
    label: 'Liabilities',
    hint: 'Outstanding balance across every tracked loan.',
  },
  totalInvestments: {
    label: 'Investments',
    hint: 'Current value of all investments, including liquid and locked holdings.',
  },
  totalAssetValue: {
    label: 'Physical assets',
    hint: 'Current value of tracked physical assets, excluding investments.',
  },
  totalRealEstate: {
    label: 'Real estate',
    hint: 'Current value of assets categorised as real estate.',
  },
  savingsPA: {
    label: 'Annual savings',
    hint: 'Annual income minus expenses counted toward spending.',
  },
  monthlyExpenses: {
    label: 'Monthly expenses',
    hint: 'Recurring expenses normalised to a monthly amount. SAVINGS entries are excluded.',
  },
  investmentPnl: {
    label: 'Unrealised P&L',
    hint: 'Current value minus invested amount. Not XIRR.',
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
  emergencyFundTarget: {
    label: 'Emergency fund target',
    hint: 'Six months of essential NEED expenses.',
  },
  emergencySurplus: {
    label: 'Emergency surplus',
    hint: 'Liquid assets above the emergency fund target.',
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
  currentAge: {
    label: 'Age',
    hint: 'Current age from your date of birth in Settings.',
  },
  retirementAge: {
    label: 'Retirement age',
    hint: 'The age you plan to retire, set in Settings.',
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
