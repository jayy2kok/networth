/**
 * EmptyState — icon, explanation and one primary action for empty lists/charts.
 * `action` is typically a Button element.
 */
export default function EmptyState({
  icon = '◇',
  title = 'Nothing here yet',
  description,
  action,
  className = '',
}) {
  return (
    <div className={`empty-state ${className}`}>
      <div className="empty-icon" aria-hidden="true">
        {icon}
      </div>
      <div className="empty-title">{title}</div>
      {description && <p className="empty-desc">{description}</p>}
      {action}
    </div>
  )
}
