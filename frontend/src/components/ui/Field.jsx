/**
 * Field — label, helper text and error message around any form control.
 * Renders ids derived from `htmlFor` so controls can point at their messages.
 */
export default function Field({
  label,
  htmlFor,
  help,
  error,
  required = false,
  children,
  className = '',
}) {
  return (
    <div className={`field ${className}`}>
      {label && (
        <label className="field__label" htmlFor={htmlFor}>
          {label}
          {required && (
            <span className="field__required" aria-hidden="true">
              *
            </span>
          )}
        </label>
      )}
      {children}
      {error ? (
        <div className="field__error" id={htmlFor ? `${htmlFor}-error` : undefined} role="alert">
          {error}
        </div>
      ) : (
        help && (
          <div className="field__help" id={htmlFor ? `${htmlFor}-help` : undefined}>
            {help}
          </div>
        )
      )}
    </div>
  )
}
