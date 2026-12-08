import { useId } from 'react'
import Field from './Field'

/**
 * Input — 40 px text input with optional prefix (e.g. ₹) and suffix (currency),
 * label, helper text and error state.
 */
export default function Input({
  label,
  id,
  help,
  error,
  required = false,
  prefix,
  suffix,
  className = '',
  ...rest
}) {
  const autoId = useId()
  const inputId = id || autoId
  const controlClass = [
    'field__input',
    prefix ? 'field__input--prefix' : '',
    suffix ? 'field__input--suffix' : '',
    className,
  ]
    .filter(Boolean)
    .join(' ')

  return (
    <Field label={label} htmlFor={inputId} help={help} error={error} required={required}>
      <div className="field__control">
        {prefix && (
          <span className="field__prefix" aria-hidden="true">
            {prefix}
          </span>
        )}
        <input
          id={inputId}
          className={controlClass}
          required={required}
          aria-invalid={error ? 'true' : undefined}
          aria-describedby={error ? `${inputId}-error` : help ? `${inputId}-help` : undefined}
          {...rest}
        />
        {suffix && (
          <span className="field__suffix" aria-hidden="true">
            {suffix}
          </span>
        )}
      </div>
    </Field>
  )
}
