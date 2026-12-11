import { DeleteIconButton } from '../ui/ActionIcons'
import Badge from '../ui/Badge'
import Button from '../ui/Button'
import { formatDay } from './formatDates'
import './domain.css'

/**
 * McpKeyRow — one MCP API key: label, scopes, created, expiry, last-used when
 * the backend provides it, revoke for active keys, and delete for revoked ones
 * (design.md §9.2/§11.9).
 */
export default function McpKeyRow({
  apiKey,
  onRevoke,
  onDelete,
  revoking = false,
  deleting = false,
}) {
  const revoked = Boolean(apiKey.revokedAt)

  return (
    <div className="mcp-key-row">
      <div className="mcp-key-row__main">
        <div className="mcp-key-row__heading">
          <span className="mcp-key-row__label">{apiKey.label}</span>
          {revoked ? <Badge variant="negative">Revoked</Badge> : null}
        </div>
        <span className="mcp-key-row__id">{apiKey.keyId}</span>
        {apiKey.scopes?.length > 0 ? (
          <div className="mcp-key-row__scopes" aria-label="Scopes">
            {apiKey.scopes.map(scope => (
              <Badge key={scope} variant="info">
                {scope}
              </Badge>
            ))}
          </div>
        ) : null}
        <div className="mcp-key-row__meta">
          {apiKey.createdAt ? <span>Created {formatDay(apiKey.createdAt)}</span> : null}
          {apiKey.expiresAt ? (
            <>
              <span aria-hidden="true">·</span>
              <span>Expires {formatDay(apiKey.expiresAt)}</span>
            </>
          ) : null}
          {apiKey.lastUsedAt ? (
            <>
              <span aria-hidden="true">·</span>
              <span>Last used {formatDay(apiKey.lastUsedAt)}</span>
            </>
          ) : null}
        </div>
      </div>

      {revoked ? (
        <DeleteIconButton
          label={`Delete ${apiKey.label}`}
          onClick={() => onDelete?.(apiKey)}
          disabled={deleting || !onDelete}
          loading={deleting}
        />
      ) : (
        <Button
          variant="danger"
          size="sm"
          onClick={() => onRevoke?.(apiKey)}
          disabled={revoking || !onRevoke}
          loading={revoking}
        >
          Revoke
        </Button>
      )}
    </div>
  )
}
