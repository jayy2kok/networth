/**
 * Copy-ready Google Apps Script for optional Gmail CAS auto-sync.
 *
 * The script runs inside the user's own Google account, reads `CAS_TOKEN` and
 * `CAS_PASSWORD` from its Script Properties, and posts at most one matching
 * CAMS/KFintech email attachment per run to the scoped NetWorth endpoint.
 * NetWorth never receives or stores the token or PAN.
 */
export function buildCasAutoSyncScript(endpoint) {
  return `/**
 * NetWorth CAS auto-sync (Google Apps Script).
 *
 * Setup:
 *   1. Project Settings > Script Properties: add CAS_TOKEN and CAS_PASSWORD.
 *   2. Run installWeeklyTrigger() once and approve the Gmail permission prompt.
 *   3. Run importLatestCasPdf() once to test an immediate import.
 *
 * Gmail access is limited to searching and labelling the CAS email you own.
 */
const CAS_ENDPOINT = '${endpoint}'
const CAS_LABEL = 'NetWorth/CAS-Imported'
const CAS_SEARCH =
  'subject:"Consolidated Account Statement" has:attachment filename:pdf -label:"NetWorth/CAS-Imported"'

function importLatestCasPdf() {
  const properties = PropertiesService.getScriptProperties()
  const token = properties.getProperty('CAS_TOKEN')
  const password = properties.getProperty('CAS_PASSWORD')
  if (!token || !password) {
    throw new Error('Set CAS_TOKEN and CAS_PASSWORD under Project Settings > Script Properties first.')
  }

  const threads = GmailApp.search(CAS_SEARCH, 0, 5)
  if (threads.length === 0) {
    Logger.log('No unprocessed CAS emails found.')
    return
  }

  // At most one email per run keeps imports inside the 10-minute cooldown.
  const thread = threads[0]

  // Gmail returns messages oldest-first; when several statements share the
  // 'Consolidated Account Statement' subject and group into one thread, walk
  // newest-to-oldest so the LATEST statement wins. Match the PDF loosely by
  // MIME type or filename, because Gmail may report application/octet-stream
  // for attachments that are still CAS PDFs.
  const attachments = []
  const messages = thread.getMessages()
  for (var m = messages.length - 1; m >= 0; m--) {
    const messageAttachments = messages[m].getAttachments()
    for (var a = 0; a < messageAttachments.length; a++) {
      const attachment = messageAttachments[a]
      const contentType = (attachment.getContentType() || '').toLowerCase()
      const name = (attachment.getName() || '').toLowerCase()
      if (contentType.indexOf('pdf') !== -1 || name.slice(-4) === '.pdf') {
        attachments.push(attachment)
      }
    }
  }
  if (attachments.length === 0) {
    Logger.log('The newest CAS email has no PDF attachment.')
    return
  }

  const response = UrlFetchApp.fetch(CAS_ENDPOINT, {
    method: 'post',
    headers: { Authorization: 'Bearer ' + token },
    muteHttpExceptions: true,
    payload: {
      password: password,
      file: attachments[0].copyBlob(),
    },
  })

  const status = response.getResponseCode()
  Logger.log('NetWorth responded with HTTP ' + status + ': ' + response.getContentText())

  if (status === 429) {
    // Rate limited: leave the email unlabelled so a later run retries it.
    return
  }
  if (status !== 200) {
    throw new Error('CAS import failed with HTTP ' + status)
  }

  // Label only after a confirmed import so failures are retried next run.
  let label = GmailApp.getUserLabelByName(CAS_LABEL)
  if (!label) {
    label = GmailApp.createLabel(CAS_LABEL)
  }
  thread.addLabel(label)
}

function installWeeklyTrigger() {
  const existing = ScriptApp.getProjectTriggers().filter(trigger => (
    trigger.getHandlerFunction() === 'importLatestCasPdf'
  ))
  existing.forEach(trigger => ScriptApp.deleteTrigger(trigger))

  // Weekly by default; switch to .everyDays(1) if you prefer daily checks.
  ScriptApp.newTrigger('importLatestCasPdf')
    .timeBased()
    .everyWeeks(1)
    .onWeekDay(ScriptApp.WeekDay.MONDAY)
    .atHour(9)
    .create()
}
`
}
