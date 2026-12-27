import { Link } from 'react-router'
import type { Payment } from '@/features/payments/api'
import { methodLabels } from '@/features/payments/labels'
import { formatDate } from '@/lib/dates'
import { formatMoney } from '@/lib/money'
import { cn } from '@/lib/utils'

/** With an invoice, each row shows only the part that paid that invoice. */
export function PaymentList({
  businessId,
  payments,
  invoiceId,
}: {
  businessId: string
  payments: Payment[]
  invoiceId?: string
}) {
  return (
    <ul className="divide-y rounded-lg border">
      {payments.map((payment) => {
        const part = payment.invoices.find((invoice) => invoice.invoiceId === invoiceId)
        const facts = [
          payment.reversal && 'Reversed',
          formatDate(payment.paidOn),
          methodLabels[payment.method],
          payment.reference,
        ]
        return (
          <li key={payment.id}>
            <Link
              to={`/businesses/${businessId}/payments/${payment.id}`}
              className="flex flex-wrap items-center justify-between gap-x-4 px-4 py-3 text-sm hover:bg-muted"
            >
              <span className="min-w-0 break-words">
                {!invoiceId && <span className="block font-medium">{payment.customerName}</span>}
                <span className="text-muted-foreground">{facts.filter(Boolean).join(' · ')}</span>
              </span>
              <span className={cn('font-medium', payment.reversal && 'line-through')}>
                {formatMoney(part?.amount ?? payment.amount)}
              </span>
            </Link>
          </li>
        )
      })}
    </ul>
  )
}
