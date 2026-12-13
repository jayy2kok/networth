/**
 * Client-side CAS PDF pre-flight checks.
 *
 * Runs entirely in the browser using `Blob.slice().arrayBuffer()`, so it needs
 * no dependency and never uploads the file. CAMS and KFintech send encrypted
 * PDFs whose trailer declares `/Encrypt`; a browser "Print to PDF" copy drops
 * that marker and usually fails server-side parsing.
 */

const PDF_HEADER = '%PDF-'
const ENCRYPT_MARKER = '/Encrypt'

const HEAD_BYTES = 16 * 1024
const TAIL_BYTES = 32 * 1024
const FULL_SCAN_BYTES = 64 * 1024

export const INVALID_PDF_ERROR =
  'This file is not a valid PDF. Please upload the original CAS PDF downloaded from CAMS or KFintech.'

export const UNENCRYPTED_PDF_WARNING =
  'This PDF does not appear password-protected. If you unlocked or re-saved it via "Print to PDF", parsing may fail — please upload the original CAMS/KFintech email attachment.'

const PDF_HEADER_BYTES = Array.from(PDF_HEADER, character => character.charCodeAt(0))
const ENCRYPT_MARKER_BYTES = Array.from(ENCRYPT_MARKER, character => character.charCodeAt(0))

/** True when the byte array contains the ASCII sequence at least once. */
function containsBytes(bytes, sequence) {
  const lastStart = bytes.length - sequence.length
  for (let start = 0; start <= lastStart; start += 1) {
    let matches = true
    for (let offset = 0; offset < sequence.length; offset += 1) {
      if (bytes[start + offset] !== sequence[offset]) {
        matches = false
        break
      }
    }
    if (matches) return true
  }
  return false
}

async function readBytes(file, start, end) {
  const buffer = await file.slice(start, end).arrayBuffer()
  return new Uint8Array(buffer)
}

function describe(encrypted) {
  return {
    valid: true,
    encrypted,
    warning: encrypted ? null : UNENCRYPTED_PDF_WARNING,
  }
}

/**
 * Inspect a File before upload.
 *
 * @param {File} file
 * @returns {Promise<{ valid: boolean, encrypted: boolean, warning?: string|null, error?: string }>}
 */
export async function inspectCasPdf(file) {
  const invalid = { valid: false, encrypted: false, error: INVALID_PDF_ERROR }
  if (!file || file.size === 0) return invalid

  try {
    if (file.size <= FULL_SCAN_BYTES) {
      const bytes = await readBytes(file, 0, file.size)
      if (!containsBytes(bytes, PDF_HEADER_BYTES)) return invalid
      return describe(containsBytes(bytes, ENCRYPT_MARKER_BYTES))
    }

    const head = await readBytes(file, 0, HEAD_BYTES)
    if (!containsBytes(head, PDF_HEADER_BYTES)) return invalid

    // `/Encrypt` normally sits in the trailer dictionary at the end, but a
    // linearised PDF can declare it up front — scan both windows.
    const tail = await readBytes(file, file.size - TAIL_BYTES, file.size)
    const encrypted =
      containsBytes(head, ENCRYPT_MARKER_BYTES) || containsBytes(tail, ENCRYPT_MARKER_BYTES)
    return describe(encrypted)
  } catch {
    // Unreadable file (moved, permissions, or a non-Blob in tests).
    return invalid
  }
}
