import { useEffect, useId, useRef, useState } from 'react'
import Badge from '../ui/Badge'
import Button from '../ui/Button'

/**
 * CasGenerationGuide — collapsible free guide that walks the user through
 * generating a CAMS/KFintech CAS PDF and importing it (design.md §9.2/§11.4).
 * Rendered inside the upload panel of CasDropZone; collapses automatically
 * once the user has CAS holdings.
 *
 * Props:
 *   open     — guide expanded
 *   onToggle — fn() toggles expanded state
 *   email    — registered investor email to send the mailback to (optional)
 */
export default function CasGenerationGuide({ open, onToggle, email }) {
  const [copied, setCopied] = useState(false)
  const [copyFailed, setCopyFailed] = useState(false)
  const copyTimer = useRef(null)
  const guideId = useId()

  useEffect(
    () => () => {
      if (copyTimer.current) window.clearTimeout(copyTimer.current)
    },
    [],
  )

  const handleCopyEmail = async () => {
    if (!email) return
    if (copyTimer.current) window.clearTimeout(copyTimer.current)
    try {
      await navigator.clipboard.writeText(email)
      setCopied(true)
      setCopyFailed(false)
      copyTimer.current = window.setTimeout(() => setCopied(false), 2000)
    } catch {
      setCopyFailed(true)
    }
  }

  const emailCopyRow = email ? (
    <span className="cas-guide__email-row">
      <code className="cas-guide__email">{email}</code>
      <Button variant="secondary" size="sm" onClick={handleCopyEmail} aria-live="polite">
        {copied ? 'Copied' : 'Copy email'}
      </Button>
    </span>
  ) : null

  return (
    <>
      <section className="cas-guide" aria-labelledby={`${guideId}-heading`}>
        <button
          type="button"
          className="cas-guide__toggle"
          aria-expanded={open}
          aria-controls={guideId}
          onClick={onToggle}
        >
          <span className="cas-guide__heading" id={`${guideId}-heading`}>
            How to generate &amp; import your CAS (Free)
          </span>
          <span className="cas-guide__chevron" aria-hidden="true">
            {open ? '−' : '+'}
          </span>
        </button>

        <div className="cas-guide__body" id={guideId} hidden={!open}>
          <div className="cas-guide__intro">
            <Badge variant="positive">Free</Badge>
            <p>
              CAMS and KFintech generate CAS PDFs for free, and NetWorth parses them with its own
              self-hosted parser — no paid aggregator or API subscription.
            </p>
          </div>

          <div className="cas-guide__methods">
            <article className="cas-guide__method">
              <h3 className="cas-guide__method-title">Method 1 — CAMS Mailback (Recommended)</h3>
              <ol className="cas-guide__steps">
                <li>
                  Open the{' '}
                  <a
                    href="https://www.camsonline.com/Investors/Statements/Consolidated-Account-Statement"
                    target="_blank"
                    rel="noopener noreferrer"
                  >
                    CAMS Consolidated Account Statement
                  </a>{' '}
                  page and request a mailback.
                </li>
                <li>
                  Select <strong>Detailed</strong> and{' '}
                  <strong>Specific Period → Since Inception</strong> so every transaction is
                  included.
                </li>
                <li>Send it to your registered email: {emailCopyRow}</li>
                <li>
                  The PDF password is your <strong>PAN in UPPERCASE</strong> (for example{' '}
                  <code>ABCDE1234F</code>).
                </li>
                <li>
                  Upload the <strong>original PDF attachment</strong> from the email — not a browser
                  “Print to PDF” copy, which can strip the encryption marker and break parsing.
                </li>
              </ol>
            </article>

            <article className="cas-guide__method">
              <h3 className="cas-guide__method-title">Method 2 — KFintech</h3>
              <ol className="cas-guide__steps">
                <li>
                  Open the{' '}
                  <a
                    href="https://mfs.kfintech.com/investor/General/ConsolidatedAccountStatement"
                    target="_blank"
                    rel="noopener noreferrer"
                  >
                    KFintech Consolidated Account Statement
                  </a>{' '}
                  page.
                </li>
                <li>
                  Choose the <strong>Detailed</strong> statement and the period{' '}
                  <strong>Since Inception</strong>.
                </li>
                <li>
                  Request the mailback to your registered email and open the attached PDF with your{' '}
                  <strong>PAN in UPPERCASE</strong>.
                </li>
                <li>Upload that original attachment here.</li>
              </ol>
            </article>
          </div>

          <div className="cas-guide__note">
            <strong>Re-importing is safe.</strong> Holdings merge in place, duplicate transactions
            are skipped, and NAVs refresh automatically every 6 hours.
          </div>
        </div>
      </section>

      {copyFailed ? (
        <span className="domain-form__field-error" role="alert">
          Copy failed. Select the email address and copy it manually.
        </span>
      ) : null}
    </>
  )
}
