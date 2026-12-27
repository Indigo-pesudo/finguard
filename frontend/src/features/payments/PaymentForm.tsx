import { useState, type ReactNode } from 'react'
import { FormField, SelectField } from '@/components/FormField'
import { SubmitForm } from '@/components/SubmitForm'
import { useRecordPayment, type Payment, type PaymentDetails } from '@/features/payments/api'
import { methodLabels } from '@/features/payments/labels'
import { todayInIndia } from '@/lib/dates'
import { formErrors } from '@/lib/formErrors'

type Props = {
  businessId: string
  customerId: string
  initialAmount?: string
  /** How the payment is split. The amount received is passed in for a payment of a single invoice. */
  allocations: (amount: string) => PaymentDetails['allocations']
  onRecorded: (payment: Payment) => void
  /** Fields that come first. They get the errors by name, such as "allocations[0].amount". */
  children?: (errors: Record<string, string>) => ReactNode
  /** With one invoice there is one amount field, so it also shows the errors of the split. */
  singleInvoice?: boolean
}

export function PaymentForm({
  businessId,
  customerId,
  initialAmount,
  allocations,
  onRecorded,
  children,
  singleInvoice = false,
}: Props) {
  const record = useRecordPayment(businessId)
  // One key per form, so pressing the button again after a lost connection cannot record it twice.
  const [key] = useState(() => crypto.randomUUID())
  const { form, fields } = formErrors(record.error)
  const splitError = Object.entries(fields).find(([name]) => name.startsWith('allocations'))?.[1]
  return (
    <SubmitForm
      submitLabel="Record payment"
      pending={record.isPending}
      error={form ?? (singleInvoice ? undefined : fields.allocations)}
      onSubmit={(values) =>
        record.mutate(
          {
            key,
            details: {
              customerId,
              paidOn: values.paidOn ?? '',
              amount: values.amount ?? '',
              method: values.method as PaymentDetails['method'],
              reference: values.reference || null,
              allocations: allocations(values.amount ?? ''),
            },
          },
          { onSuccess: onRecorded },
        )
      }
    >
      {children?.(fields)}
      <div className="grid max-w-xl gap-4 sm:grid-cols-2">
        <FormField
          label="Amount received in ₹"
          name="amount"
          inputMode="decimal"
          defaultValue={initialAmount}
          hint="Only money that reached you. Leave out tax (TDS) that the customer deducted."
          error={fields.amount ?? (singleInvoice ? splitError : undefined)}
        />
        <FormField
          label="Payment date"
          name="paidOn"
          type="date"
          defaultValue={todayInIndia()}
          error={fields.paidOn}
        />
        <SelectField label="Method" name="method" error={fields.method}>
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
          error={fields.reference}
        />
      </div>
    </SubmitForm>
  )
}
