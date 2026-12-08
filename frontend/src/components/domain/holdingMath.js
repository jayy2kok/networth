/**
 * Holding valuation helpers. Display uses the INR-normalised fields the API
 * already provides (`currentValueINR` / `investedValueINR`) and falls back to
 * the raw value only when the normalised field is absent (design.md §10).
 */

function finiteOrZero(value) {
  return typeof value === 'number' && Number.isFinite(value) ? value : 0
}

export function holdingCurrentValue(holding) {
  return finiteOrZero(holding?.currentValueINR ?? holding?.currentValue)
}

export function holdingInvestedValue(holding) {
  return finiteOrZero(holding?.investedValueINR ?? holding?.investedValue)
}

export function holdingPnl(holding) {
  const invested = holdingInvestedValue(holding)
  const current = holdingCurrentValue(holding)
  const amount = current - invested
  return {
    invested,
    current,
    amount,
    percent: invested > 0 ? (amount / invested) * 100 : null,
  }
}

/** Presentation tone for a signed amount, used for the `is-*` colour classes. */
export function pnlTone(amount) {
  if (amount > 0) return 'positive'
  if (amount < 0) return 'negative'
  return 'neutral'
}

export function groupTotals(holdings = []) {
  let invested = 0
  let current = 0
  holdings.forEach(holding => {
    invested += holdingInvestedValue(holding)
    current += holdingCurrentValue(holding)
  })
  const amount = current - invested
  return {
    invested,
    current,
    amount,
    percent: invested > 0 ? (amount / invested) * 100 : null,
  }
}
