import { useId } from 'react'

/**
 * Tooltip — keyboard-focusable info trigger with a popover bubble.
 * Not hover-only: the trigger is a real button, so focus reveals the text.
 */
export default function Tooltip({ text, label = 'More information' }) {
  const id = useId()
  return (
    <span className="tooltip">
      <button type="button" className="tooltip__trigger" aria-label={label} aria-describedby={id}>
        ?
      </button>
      <span role="tooltip" id={id} className="tooltip__bubble">
        {text}
      </span>
    </span>
  )
}
