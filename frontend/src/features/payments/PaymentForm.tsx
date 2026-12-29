import { useState, type ReactNode } from 'react'
import { FormField } from '@/components/FormField'
import { SubmitForm } from '@/components/SubmitForm'
import { paidValues, useRecordPayment, type Payment, type PaymentDetails } from '@/features/payments/api'
import { PaidFields } from '@/features/payments/PaidFields'
import { TdsField } from '@/features/tds/TdsField'
import { formErrors } from '@/lib/formErrors'

type Props = {
  businessId: string
  customerId: string
  initialAmount?: string
  /** How the payment is split. The amount received and the TDS are passed in for a payment of a single invoice. */
  allocations: (amount: string, tds: string | null) => PaymentDetails['allocations']
  onRecorded: (payment: Payment) => void
  /** Fields that come first. They get the errors by name, such as "allocations[0].amount". */
  children?: (errors: Record<string, string>) => ReactNode
  /** With one invoice there is one amount field, so it also shows the errors of the split. */
  singleInvoice?: { beforeTax: string }
}

export function PaymentForm({
  businessId,
  customerId,
  initialAmount,
  allocations,
  onRecorded,
  children,
  singleInvoice,
}: Props) {
  const record = useRecordPayment(businessId)
  // One key per form, so pressing the button again after a lost connection cannot record it twice.
  const [key] = useState(() => crypto.randomUUID())
  const { form, fields } = formErrors(record.error)
  const splitError = Object.entries(fields).find(
    ([name]) => name.startsWith('allocations') && !name.endsWith('.tds'),
  )?.[1]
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
              amount: values.amount ?? '',
              ...paidValues(values),
              allocations: allocations(values.amount ?? '', values.tds?.trim() || null),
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
        {singleInvoice && (
          <TdsField
            label="TDS deducted in ₹ (optional)"
            name="tds"
            beforeTax={singleInvoice.beforeTax}
            error={fields['allocations[0].tds']}
          />
        )}
        <PaidFields errors={fields} />
      </div>
    </SubmitForm>
  )
}
