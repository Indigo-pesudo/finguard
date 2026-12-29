import { useState } from 'react'
import { Link } from 'react-router'
import { TextAreaField } from '@/components/FormField'
import { QueryStatus } from '@/components/QueryStatus'
import { SubmitForm } from '@/components/SubmitForm'
import { Button } from '@/components/ui/button'
import type { Invoice } from '@/features/invoices/api'
import type { Business } from '@/features/organizations/api'
import { useInvoiceTds, useReverseTds, type Tds } from '@/features/tds/api'
import { formatDate } from '@/lib/dates'
import { formErrors } from '@/lib/formErrors'
import { formatMoney } from '@/lib/money'
import { cn } from '@/lib/utils'

/** Not printed, like the payments. */
export function InvoiceTds({ business, invoice }: { business: Business; invoice: Invoice }) {
  const tds = useInvoiceTds(business.id, invoice.id)
  const canRecord = business.role !== 'VIEWER' && Number(invoice.balance?.outstanding ?? 0) > 0
  if (tds.data?.length === 0 && !canRecord) return null
  return (
    <section aria-labelledby="tds" className="mt-10 print:hidden">
      <h2 id="tds" className="mb-2 text-lg font-semibold">
        Tax deducted by the customer (TDS)
      </h2>
      {canRecord && (
        <p className="mb-4 text-sm">
          With a new payment, enter it in the payment form. For an earlier payment,{' '}
          <Link to={`/businesses/${business.id}/invoices/${invoice.id}/tds`} className="font-medium underline">
            record TDS alone
          </Link>
          .
        </p>
      )}
      {!tds.data ? (
        <QueryStatus error={tds.error} onRetry={() => tds.refetch()} />
      ) : (
        tds.data.length > 0 && (
          <ul className="divide-y rounded-lg border">
            {tds.data.map((item) => (
              <li key={item.id} className="px-4 py-3 text-sm">
                <div className="flex flex-wrap items-center justify-between gap-x-4">
                  <span className="min-w-0 break-words text-muted-foreground">
                    {[item.reversal && 'Reversed', formatDate(item.deductedOn), item.reversal?.reason]
                      .filter(Boolean)
                      .join(' · ')}
                    {item.paymentId && (
                      <>
                        {' · '}
                        <Link to={`/businesses/${business.id}/payments/${item.paymentId}`} className="underline">
                          With a payment
                        </Link>
                      </>
                    )}
                  </span>
                  <span className={cn('font-medium', item.reversal && 'line-through')}>{formatMoney(item.amount)}</span>
                </div>
                {business.role === 'OWNER' && !item.reversal && !item.paymentId && (
                  <ReverseTds businessId={business.id} tds={item} />
                )}
              </li>
            ))}
          </ul>
        )
      )}
    </section>
  )
}

function ReverseTds({ businessId, tds }: { businessId: string; tds: Tds }) {
  const reverse = useReverseTds(businessId, tds.id)
  const [open, setOpen] = useState(false)
  const errors = formErrors(reverse.error)
  if (!open) {
    return (
      <Button
        variant="outline"
        size="sm"
        className="mt-2"
        aria-label={`Reverse TDS of ${formatMoney(tds.amount)}`}
        onClick={() => setOpen(true)}
      >
        Reverse
      </Button>
    )
  }
  return (
    <div className="mt-3 max-w-md">
      <p className="mb-3 text-muted-foreground">
        It stays in the list, and the amount is owed again. This cannot be undone.
      </p>
      <SubmitForm
        submitLabel="Reverse TDS"
        pending={reverse.isPending}
        error={errors.form}
        onSubmit={(values) => reverse.mutate(values.reason ?? '')}
      >
        <TextAreaField label="Reason" name="reason" maxLength={500} error={errors.fields.reason} />
      </SubmitForm>
    </div>
  )
}
