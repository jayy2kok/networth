/**
 * Badge / tag — uppercase mono label. Variants map to semantic tones:
 * need|info|home-loan, want|warning|real-estate, savings|etf|salary|positive,
 * equity|rental|retirals|accent, liability|negative, and neutral default.
 */
export default function Badge({ variant = 'default', children, className = '' }) {
  const tone = String(variant).toLowerCase().replace(/_/g, '-')
  return <span className={`badge badge--${tone} ${className}`}>{children}</span>
}
