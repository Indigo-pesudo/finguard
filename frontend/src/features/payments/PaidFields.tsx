import { FormField, SelectField } from '@/components/FormField'
import { methodLabels } from '@/features/payments/labels'
import { todayInIndia } from '@/lib/dates'

/** When and how money was received or paid. Read the values with paidValues. */
export function PaidFields({ errors, prefix = '' }: { errors: Record<string, string>; prefix?: string }) {
  return (
    <>
      <FormField
        label="Payment date"
        name="paidOn"
        type="date"
        defaultValue={todayInIndia()}
        error={errors[`${prefix}paidOn`]}
      />
      <SelectField label="Method" name="method" error={errors[`${prefix}method`]}>
        {Object.entries(methodLabels).map(([value, label]) => (
          <option key={value} value={value}>
            {label}
          </option>
        ))}
      </SelectField>
      <FormField
        label="Reference (optional)"
        name="reference"
        maxLength={100}
        hint="Such as a UPI or cheque number."
        error={errors[`${prefix}reference`]}
      />
    </>
  )
}
