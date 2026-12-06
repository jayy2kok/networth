/** Skeleton — shimmer placeholder; variants: text, title, card, chart, circle. */
export default function Skeleton({ variant = 'text', className = '', ...rest }) {
  return (
    <span className={`skeleton skeleton--${variant} ${className}`} aria-hidden="true" {...rest} />
  )
}
