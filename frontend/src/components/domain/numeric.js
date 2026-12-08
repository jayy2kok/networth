/** Parse a form input into a finite number, or null when blank/invalid. */
export function toNumberOrNull(value) {
  if (value === '' || value == null) return null
  const parsed = Number(value)
  return Number.isFinite(parsed) ? parsed : null
}

/** Seed a form input from a numeric API value. */
export function toInputValue(value) {
  return value == null ? '' : String(value)
}
