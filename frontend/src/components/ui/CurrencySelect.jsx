import Select from './Select'

const CURRENCIES = ['INR', 'USD', 'EUR', 'GBP', 'AED', 'SGD', 'AUD', 'CAD', 'JPY', 'CHF']

/**
 * CurrencySelect — ISO code picker limited to the currencies the server can convert (INR default).
 * `onChange` receives the selected code.
 */
export default function CurrencySelect({
  label = 'Currency',
  value = 'INR',
  onChange,
  help = 'Amounts are converted to INR by the server.',
  ...rest
}) {
  return (
    <Select
      label={label}
      options={CURRENCIES}
      value={value}
      onChange={event => onChange?.(event.target.value)}
      help={help}
      {...rest}
    />
  )
}
