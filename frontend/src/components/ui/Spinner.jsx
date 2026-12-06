/** Spinner — sizes sm | md | lg; announces a loading status. */
export default function Spinner({ size = 'md', label = 'Loading', className = '' }) {
  const sizeClass = size === 'md' ? '' : `spinner--${size}`
  return <span className={`spinner ${sizeClass} ${className}`} role="status" aria-label={label} />
}
