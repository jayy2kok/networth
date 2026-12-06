import { useId } from 'react'
import Input from './Input'

const CURRENCIES = ['INR', 'USD', 'EUR', 'GBP', 'AED', 'SGD', 'AUD', 'CAD', 'JPY', 'CHF']

/**
 * CurrencySelect — ISO code with native search via a datalist (INR default).
 * `onChange` receives the uppercased code.
 */
export default function CurrencySelect({
  label = 'Currency',
  value = 'INR',
  onChange,
  help = 'Amounts are converted to INR by the server.',
  ...rest
}) {
  const listId = useId()

  return (
    <>
      <Input
        label={label}
        list={listId}
        value={value}
        onChange={event => onChange?.(event.target.value.toUpperCase())}
        help={help}
        maxLength={3}
        autoComplete="off"
        spellCheck={false}
        suffix={
          <svg width="16" height="16" viewBox="0 0 20 20" fill="none" aria-hidden="true">
            <path
              d="m5.5 7.5 4.5 4.5 4.5-4.5"
              stroke="currentColor"
              strokeWidth="1.6"
              strokeLinecap="round"
              strokeLinejoin="round"
            />
          </svg>
        }
        {...rest}
      />
      <datalist id={listId}>
        {CURRENCIES.map(code => (
          <option key={code} value={code}>
            {code}
          </option>
        ))}
      </datalist>
    </>
  )
}
