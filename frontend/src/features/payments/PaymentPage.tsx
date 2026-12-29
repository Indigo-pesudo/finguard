import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { TextAreaField } from '@/components/FormField'
import { QueryStatus } from '@/components/QueryStatus'
import { SubmitForm } from '@/components/SubmitForm'
import { Button } from '@/components/ui/button'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { usePayment, useReversePayment } from '@/features/payments/api'
import { methodLabels } from '@/features/payments/labels'
import { formatDate, formatMoment } from '@/lib/dates'
import { formErrors } from '@/lib/formErrors'
import { formatMoney } from '@/lib/money'

export function PaymentPage() {
  const business = useCurrentBusiness()
  const { paymentId = '' } = useParams()
  const payment = usePayment(business.id, paymentId)
  if (!payment.data) return <QueryStatus error={payment.error} onRetry={() => payment.refetch()} />
  const { customerName, amount, paidOn, method, reference, invoices, reversal } = payment.data
  const facts = [
    ['Customer', customerName],
    ['Date', formatDate(paidOn)],
    ['Method', methodLabels[method]],
    ...(reference ? [['Reference', reference]] : []),
  ]
  return (
    <>
      <Link to={`/businesses/${business.id}/payments`} className="mb-4 inline-block text-sm underline">
        All payments
      </Link>
      <h1 className="mb-4 text-2xl font-semibold">Payment of {formatMoney(amount)}</h1>
      {reversal && (
        <p className="mb-4 rounded-lg border-2 border-destructive px-4 py-3 text-sm break-words text-destructive">
          <strong>Reversed</strong> on {formatMoment(reversal.reversedAt)}. Reason: {reversal.reason}
        </p>
      )}
      <dl className="mb-6 flex flex-wrap gap-x-10 gap-y-2 text-sm">
        {facts.map(([label, value]) => (
          <div key={label} className="min-w-0">
            <dt className="text-muted-foreground">{label}</dt>
            <dd className="font-medium break-words">{value}</dd>
          </div>
        ))}
      </dl>
      <h2 className="mb-2 text-lg font-semibold">Invoices</h2>
      <ul className="divide-y rounded-lg border">
        {invoices.map((invoice) => (
          <li key={invoice.invoiceId}>
            <Link
              to={`/businesses/${business.id}/invoices/${invoice.invoiceId}`}
              className="flex justify-between gap-4 px-4 py-3 text-sm hover:bg-muted"
            >
              <span className="font-medium">{invoice.invoiceNumber}</span>
              <span>
                {formatMoney(invoice.amount)}
                {invoice.tds && ` and ${formatMoney(invoice.tds)} TDS`}
              </span>
            </Link>
          </li>
        ))}
      </ul>
      {business.role === 'OWNER' && !reversal && <ReversePayment businessId={business.id} paymentId={paymentId} />}
    </>
  )
}

function ReversePayment({ businessId, paymentId }: { businessId: string; paymentId: string }) {
  const reverse = useReversePayment(businessId, paymentId)
  const [open, setOpen] = useState(false)
  const errors = formErrors(reverse.error)
  return (
    <section className="mt-10 max-w-md">
      {!open ? (
        <Button variant="destructive" onClick={() => setOpen(true)}>
          Reverse this payment
        </Button>
      ) : (
        <>
          <h2 className="mb-1 text-lg font-semibold">Reverse this payment</h2>
          <p className="mb-4 text-sm text-muted-foreground">
            Use this if it was recorded by mistake or did not go through. It stays in the list, and its invoices are owed
            again. TDS recorded with it is reversed too. This cannot be undone.
          </p>
          <SubmitForm
            submitLabel="Reverse payment"
            pending={reverse.isPending}
            error={errors.form}
            onSubmit={(values) => reverse.mutate(values.reason ?? '')}
          >
            <TextAreaField label="Reason" name="reason" maxLength={500} error={errors.fields.reason} />
          </SubmitForm>
        </>
      )}
    </section>
  )
}
