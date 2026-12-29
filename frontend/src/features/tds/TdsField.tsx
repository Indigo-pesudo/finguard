import { useState, type ComponentProps } from 'react'
import { FormField } from '@/components/FormField'
import { formatMoney } from '@/lib/money'

type Props = Omit<ComponentProps<typeof FormField>, 'hint' | 'inputMode' | 'value' | 'defaultValue' | 'onChange'> & {
  /** What the percentage is of. */
  beforeTax: string
  onValue?: (value: string) => void
}

/** Shows the amount as a percentage of the invoice, so a wrong one stands out. Nothing is calculated for the user. */
export function TdsField({ beforeTax, onValue, ...field }: Props) {
  const [value, setValue] = useState('')
  const percentage = (Number(value) / Number(beforeTax)) * 100
  return (
    <FormField
      {...field}
      inputMode="decimal"
      value={value}
      onChange={(event) => {
        setValue(event.target.value)
        onValue?.(event.target.value)
      }}
      hint={
        percentage > 0 && Number.isFinite(percentage)
          ? `${Number(percentage.toFixed(2))}% of ${formatMoney(beforeTax)}, the amount before GST.`
          : 'Tax that the customer kept back.'
      }
    />
  )
}
