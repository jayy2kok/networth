import Input from './Input'

/** DatePicker — native date input with the shared field treatment. */
export default function DatePicker({ label = 'Date', ...rest }) {
  return <Input type="date" label={label} {...rest} />
}
