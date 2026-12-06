import EmptyState from './EmptyState'

/**
 * Table — sticky header, row hover and horizontal overflow.
 * columns: [{ key, header, align?: 'right', render?: (row) => node }]
 * Rows fall back to row[rowKey] when `render` is absent.
 */
export default function Table({
  columns,
  rows,
  rowKey = 'id',
  empty,
  emptyTitle = 'No records yet',
  emptyDescription,
  className = '',
}) {
  if (rows.length === 0) {
    return (
      empty ?? (
        <EmptyState title={emptyTitle} description={emptyDescription} className={className} />
      )
    )
  }

  return (
    <div className={`table-wrap ${className}`}>
      <table className="data-table">
        <thead>
          <tr>
            {columns.map(column => (
              <th
                key={column.key}
                scope="col"
                className={column.align === 'right' ? 'text-right' : undefined}
              >
                {column.header}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rows.map(row => (
            <tr key={row[rowKey]}>
              {columns.map(column => (
                <td
                  key={column.key}
                  className={column.align === 'right' ? 'text-right' : undefined}
                >
                  {column.render ? column.render(row) : row[column.key]}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
