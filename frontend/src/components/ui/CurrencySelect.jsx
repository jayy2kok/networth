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
