import { useState, useRef, useCallback, useEffect } from 'react'
import * as profileApi from '../../services/profile'
import Modal from './Modal'

/**
 * CAS PDF drop zone modal.
 * Accepts a CAS PDF file (drag-drop or click), prompts for password,
 * and calls the /api/cas/import endpoint.
 *
 * Props:
 *   open        — boolean
 *   initialFile — optional File to pre-load (e.g. dropped on the ImportStrip)
 *   onClose     — fn()
 *   onImported  — fn(result) called after successful import
 *   onStatus    — fn({ state, message, summary }) reporting upload progress
 */
export default function CasDropZone({ open, initialFile, onClose, onImported, onStatus }) {
  const [file, setFile] = useState(null)
  const [password, setPassword] = useState('')
  const [dragging, setDragging] = useState(false)
  const [uploading, setUploading] = useState(false)
  const [progress, setProgress] = useState(0) // simulated 0-100
  const [result, setResult] = useState(null)
  const [error, setError] = useState(null)
  const inputRef = useRef(null)
  // Upload progress timers — cleared on close/unmount (review-c D10).
  const tickerRef = useRef(null)
  const parsingTimerRef = useRef(null)

  const clearTimers = useCallback(() => {
    if (tickerRef.current) {
      clearInterval(tickerRef.current)
      tickerRef.current = null
    }
    if (parsingTimerRef.current) {
      window.clearTimeout(parsingTimerRef.current)
      parsingTimerRef.current = null
    }
  }, [])

  // Never leak the simulated-progress timers after unmount.
  useEffect(() => clearTimers, [clearTimers])

  // Seed (or clear) the chosen file each time the dialog opens.
  useEffect(() => {
    if (!open) return
    setResult(null)
    setProgress(0)
    setError(null)
    if (!initialFile) {
      setFile(null)
      return
    }
    if (!initialFile.name.toLowerCase().endsWith('.pdf')) {
      setFile(null)
      setError('Only PDF files are supported.')
      return
    }
    if (initialFile.size > 20 * 1024 * 1024) {
      setFile(null)
      setError('File is too large (max 20 MB).')
      return
    }
    setFile(initialFile)
  }, [open, initialFile])

  const reset = () => {
    setFile(null)
    setPassword('')
    setDragging(false)
    setUploading(false)
    setProgress(0)
    setResult(null)
    setError(null)
  }

  const handleClose = () => {
    clearTimers()
    reset()
    onClose()
  }

  const acceptFile = f => {
    if (!f) return
    if (!f.name.toLowerCase().endsWith('.pdf')) {
      setError('Only PDF files are supported.')
      return
    }
    if (f.size > 20 * 1024 * 1024) {
      setError('File is too large (max 20 MB).')
      return
    }
    setError(null)
    setFile(f)
  }

  const onDrop = useCallback(e => {
    e.preventDefault()
    setDragging(false)
    const f = e.dataTransfer.files?.[0]
    acceptFile(f)
  }, [])

  const onDragOver = e => {
    e.preventDefault()
    setDragging(true)
  }
  const onDragLeave = () => setDragging(false)
  const onFileInput = e => acceptFile(e.target.files?.[0])

  const handleImport = async () => {
    if (!file) {
      setError('Please select a CAS PDF file.')
      return
    }
    if (!password.trim()) {
      setError('Please enter the PDF password.')
      return
    }

    setUploading(true)
    setError(null)
    setProgress(10)
    onStatus?.({ state: 'uploading', message: 'Uploading your CAS PDF…' })

    // Simulate progress while waiting
    tickerRef.current = setInterval(() => {
      setProgress(p => Math.min(p + 10, 85))
    }, 600)
    parsingTimerRef.current = window.setTimeout(() => {
      onStatus?.({ state: 'parsing', message: 'Parsing your statement…' })
    }, 1200)

    try {
      const res = await profileApi.importCAS(file, password.trim())
      clearTimers()
      setProgress(100)
      setResult(res)
      const summary = `${(res.schemesImported || 0) + (res.schemesUpdated || 0)} schemes, ${res.transactionsAdded || 0} transactions`
      onStatus?.({
        state: res.warnings?.length > 0 ? 'partial' : 'success',
        summary,
      })
    } catch (e) {
      clearTimers()
      // GlobalExceptionHandler returns { error: "..." }; fall back to message.
      const message =
        e.response?.data?.error ||
        e.response?.data?.message ||
        'Import failed. Check the password or try again.'
      setError(message)
      onStatus?.({ state: 'error', message })
    } finally {
      setUploading(false)
    }
  }

  if (!open) return null

  return (
    <Modal open={open} onClose={handleClose} title="Import CAS PDF">
      {result ? (
        /* ── Import Success ── */
        <div>
          <div
            style={{
              display: 'flex',
              alignItems: 'center',
              gap: '0.75rem',
              marginBottom: '1.25rem',
              padding: '1rem',
              background: 'var(--color-positive-soft)',
              borderRadius: 10,
              border: '1px solid color-mix(in srgb, var(--color-positive) 28%, transparent)',
            }}
          >
            <span style={{ fontSize: '2rem' }}>✅</span>
            <div>
              <div style={{ fontWeight: 700, color: 'var(--color-success)' }}>
                Import Successful!
              </div>
              <div
                style={{
                  fontSize: '0.8125rem',
                  color: 'var(--color-text-secondary)',
                  marginTop: 2,
                }}
              >
                {result.fileType} • {result.investorName}
              </div>
            </div>
          </div>

          <div
            style={{
              display: 'grid',
              gridTemplateColumns: '1fr 1fr',
              gap: '0.75rem',
              marginBottom: '1rem',
            }}
          >
            {[
              ['Schemes Imported', result.schemesImported],
              ['Schemes Updated', result.schemesUpdated],
              ['Transactions Added', result.transactionsAdded],
              ['Duplicates Skipped', result.transactionsSkipped],
            ].map(([label, val]) => (
              <div
                key={label}
                style={{
                  padding: '0.75rem',
                  background: 'var(--color-surface-secondary)',
                  borderRadius: 8,
                  textAlign: 'center',
                }}
              >
                <div style={{ fontSize: '1.25rem', fontWeight: 700 }}>{val}</div>
                <div
                  style={{
                    fontSize: '0.75rem',
                    color: 'var(--color-text-secondary)',
                    marginTop: 2,
                  }}
                >
                  {label}
                </div>
              </div>
            ))}
          </div>

          {result.warnings?.length > 0 && (
            <div
              style={{
                padding: '0.75rem 1rem',
                borderRadius: 8,
                marginBottom: '1rem',
                background: 'color-mix(in srgb, var(--color-warning) 8%, transparent)',
                border: '1px solid color-mix(in srgb, var(--color-warning) 25%, transparent)',
                fontSize: '0.8125rem',
                color: 'var(--color-warning)',
              }}
            >
              ⚠️ {result.warnings.length} warning(s):
              <ul style={{ margin: '0.25rem 0 0 1rem', padding: 0 }}>
                {result.warnings.slice(0, 3).map(w => (
                  <li key={w}>{w}</li>
                ))}
                {result.warnings.length > 3 && <li>…and {result.warnings.length - 3} more</li>}
              </ul>
            </div>
          )}

          <div className="modal-footer">
            <button
              type="button"
              className="btn btn-primary"
              onClick={() => {
                onImported(result)
                handleClose()
              }}
            >
              Done
            </button>
          </div>
        </div>
      ) : (
        /* ── Upload Form ── */
        <div>
          {/* Drop zone */}
          <div
            id="cas-dropzone"
            role="button"
            tabIndex={0}
            onDrop={onDrop}
            onDragOver={onDragOver}
            onDragLeave={onDragLeave}
            onClick={() => !file && inputRef.current?.click()}
            onKeyDown={e => {
              if ((e.key === 'Enter' || e.key === ' ') && !file) {
                e.preventDefault()
                inputRef.current?.click()
              }
            }}
            style={{
              border: `2px dashed ${dragging ? 'var(--color-accent)' : file ? 'var(--color-success)' : 'var(--color-border)'}`,
              borderRadius: 12,
              padding: '2rem 1.5rem',
              textAlign: 'center',
              cursor: file ? 'default' : 'pointer',
              background: dragging
                ? 'var(--color-surface-hover)'
                : file
                  ? 'var(--color-positive-soft)'
                  : 'var(--color-surface-secondary)',
              transition: 'all 0.2s ease',
              marginBottom: '1.25rem',
            }}
          >
            <input
              ref={inputRef}
              type="file"
              accept=".pdf"
              style={{ display: 'none' }}
              onChange={onFileInput}
            />
            {file ? (
              <>
                <div style={{ fontSize: '2.5rem', marginBottom: '0.5rem' }}>📄</div>
                <div
                  style={{
                    fontWeight: 600,
                    color: 'var(--color-success)',
                    marginBottom: '0.25rem',
                  }}
                >
                  {file.name}
                </div>
                <div style={{ fontSize: '0.8125rem', color: 'var(--color-text-secondary)' }}>
                  {(file.size / 1024).toFixed(1)} KB
                </div>
                <button
                  type="button"
                  className="btn btn-ghost btn-sm"
                  style={{ marginTop: '0.75rem' }}
                  onClick={e => {
                    e.stopPropagation()
                    setFile(null)
                  }}
                >
                  Remove
                </button>
              </>
            ) : (
              <>
                <div style={{ fontSize: '2.5rem', marginBottom: '0.75rem' }}>
                  {dragging ? '📥' : '☁️'}
                </div>
                <div style={{ fontWeight: 600, marginBottom: '0.25rem' }}>
                  {dragging ? 'Drop it here!' : 'Drop your CAS PDF here'}
                </div>
                <div style={{ fontSize: '0.8125rem', color: 'var(--color-text-secondary)' }}>
                  or{' '}
                  <button
                    type="button"
                    onClick={e => {
                      e.stopPropagation()
                      inputRef.current?.click()
                    }}
                    style={{
                      color: 'var(--color-accent)',
                      textDecoration: 'underline',
                      cursor: 'pointer',
                    }}
                  >
                    click to browse
                  </button>
                </div>
                <div
                  style={{
                    fontSize: '0.75rem',
                    color: 'var(--color-text-secondary)',
                    marginTop: '0.5rem',
                  }}
                >
                  Supports CAMS and KFintech PDFs (max 20 MB)
                </div>
              </>
            )}
          </div>

          {/* Password */}
          <div className="form-field" style={{ marginBottom: '1.25rem' }}>
            <label className="form-label" htmlFor="cas-password-input">
              CAS Password
            </label>
            <input
              id="cas-password-input"
              className="form-input"
              type="password"
              placeholder="Your PAN number (e.g. ABCDE1234F)"
              value={password}
              onChange={e => setPassword(e.target.value)}
              onKeyDown={e => e.key === 'Enter' && handleImport()}
              autoComplete="off"
            />
            <div
              style={{
                fontSize: '0.75rem',
                color: 'var(--color-text-secondary)',
                marginTop: '0.3rem',
              }}
            >
              Used only for parsing. Never stored.
            </div>
          </div>

          {/* Progress bar */}
          {uploading && (
            <div
              style={{
                height: 4,
                borderRadius: 2,
                background: 'var(--color-border)',
                overflow: 'hidden',
                marginBottom: '1rem',
              }}
            >
              <div
                style={{
                  height: '100%',
                  width: `${progress}%`,
                  background: 'var(--color-accent)',
                  transition: 'width 0.5s ease',
                  borderRadius: 2,
                }}
              />
            </div>
          )}

          {error && (
            <div className="form-error" style={{ marginBottom: '1rem' }}>
              {error}
            </div>
          )}

          <div className="modal-footer">
            <button
              type="button"
              className="btn btn-ghost"
              onClick={handleClose}
              disabled={uploading}
            >
              Cancel
            </button>
            <button
              type="button"
              id="cas-import-btn"
              className="btn btn-primary"
              onClick={handleImport}
              disabled={uploading || !file}
            >
              {uploading ? `Importing… ${progress}%` : '📥 Import'}
            </button>
          </div>
        </div>
      )}
    </Modal>
  )
}
