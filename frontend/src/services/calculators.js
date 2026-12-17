import api from './api'

/*
 * Public calculator registry (Issue #35). Endpoints are unauthenticated, so
 * these calls succeed even when the visitor has no session. The axios base
 * URL is /api, so '/v1/calculators' resolves to /api/v1/calculators (the
 * canonical versioned route; /api/calculators aliases exist but the frontend
 * always uses v1).
 */

/** Returns the full catalogue sorted by category then id. */
export async function listCalculators() {
  const { data } = await api.get('/v1/calculators')
  return data.calculators || []
}

/** Returns one calculator's input schema, defaults and assumptions. */
export async function getCalculator(id) {
  const { data } = await api.get(`/v1/calculators/${encodeURIComponent(id)}`)
  // Normalize the contract's snake_case field name (input_schema) to the
  // camelCase the consumer uses, so pages never touch API casing.
  return { ...data, inputSchema: data.input_schema }
}

/** Executes a calculator with the given raw inputs and returns the result. */
export async function executeCalculator(id, inputs) {
  const { data } = await api.post(`/v1/calculators/${encodeURIComponent(id)}`, { inputs })
  return data
}
