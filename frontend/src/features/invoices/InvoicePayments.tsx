import { Link } from 'react-router'
import { QueryStatus } from '@/components/QueryStatus'
import type { Invoice } from '@/features/invoices/api'
import { balanceLabel } from '@/features/invoices/labels'
import type { Business } from '@/features/organizations/api'
import { usePayments } from '@/features/payments/api'
import { PaymentList } from '@/features/payments/PaymentList'
import { formatMoney } from '@/lib/money'

/** What was received and is still owed. Not printed, because it changes after the invoice is sent. */
export function InvoicePayments({ business, invoice }: { business: Business; invoice: Invoice }) {
  const payments = usePayments(business.id, 0, invoice.id)
  const { balance } = invoice
  if (!balance && !payments.data?.payments.length) return null
  return (
    <section aria-labelledby="payments" className="mt-10 print:hidden">
      <h2 id="payments" className="mb-2 text-lg font-semibold">
        Payments
      </h2>
      {balance && (
        <>
          <p className="text-sm">
            <strong>{balanceLabel(balance)}</strong> · {formatMoney(balance.received)} received ·{' '}
            {Number(balance.deducted) > 0 && `${formatMoney(balance.deducted)} TDS · `}
            {Number(balance.credited) > 0 && `${formatMoney(balance.credited)} credited · `}
            {formatMoney(balance.outstanding)} still owed
          </p>
          {balance.status === 'PARTLY_PAID' && (
            <p className="mt-1 text-sm text-muted-foreground">
              If the customer deducted tax (TDS), record it below. Otherwise it stays owed.
            </p>
          )}
          {Number(balance.outstanding) > 0 && business.role !== 'VIEWER' && (
            <Link
              to={`/businesses/${business.id}/payments/new?invoice=${invoice.id}`}
              className="mt-2 inline-block text-sm font-medium underline"
            >
              Record a payment
            </Link>
          )}
        </>
      )}
      <div className="mt-4">
        {!payments.data ? (
          <QueryStatus error={payments.error} onRetry={() => payments.refetch()} />
        ) : (
          payments.data.payments.length > 0 && (
            <PaymentList businessId={business.id} payments={payments.data.payments} invoiceId={invoice.id} />
          )
        )}
        {payments.data?.hasMore && (
          <p className="mt-2 text-sm text-muted-foreground">Older payments are on the Payments page.</p>
        )}
      </div>
    </section>
  )
}
