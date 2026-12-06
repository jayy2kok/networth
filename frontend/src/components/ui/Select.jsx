import { useId } from 'react'
import Field from './Field'

/**
 * Select — native select with label, helper text and error state.
 * Options are strings or { value, label }.
 */
export default function Select({
  label,
  id,
  help,
  error,
  required = false,
  options = [],
  placeholder,
  className = '',
  ...rest
}) {
  const autoId = useId()
  const selectId = id || autoId

  return (
    <Field label={label} htmlFor={selectId} help={help} error={error} required={required}>
      <div className="field__control">
        <select
          id={selectId}
          className={`field__select ${className}`}
          required={required}
          aria-invalid={error ? 'true' : undefined}
          aria-describedby={error ? `${selectId}-error` : help ? `${selectId}-help` : undefined}
          {...rest}
        >
          {placeholder && <option value="">{placeholder}</option>}
          {options.map(option => {
            const optionValue = typeof option === 'string' ? option : option.value
            const optionLabel = typeof option === 'string' ? option : option.label
            return (
              <option key={optionValue} value={optionValue}>
                {optionLabel}
              </option>
            )
          })}
        </select>
      </div>
    </Field>
  )
}
