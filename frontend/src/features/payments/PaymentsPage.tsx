import { useState } from 'react'
import { Link } from 'react-router'
import { PageButtons } from '@/components/PageButtons'
import { QueryStatus } from '@/components/QueryStatus'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { usePayments } from '@/features/payments/api'
import { PaymentList } from '@/features/payments/PaymentList'

export function PaymentsPage() {
  const business = useCurrentBusiness()
  const [page, setPage] = useState(0)
  const payments = usePayments(business.id, page)
  return (
    <>
      <div className="mb-6 flex flex-wrap items-center justify-between gap-4">
        <h1 className="text-2xl font-semibold">Payments</h1>
        <div className="flex gap-4 text-sm font-medium">
          <Link to="tds" className="underline">
            TDS by year
          </Link>
          {business.role !== 'VIEWER' && (
            <Link to="new" className="underline">
              Record a payment
            </Link>
          )}
        </div>
      </div>
      {!payments.data ? (
        <QueryStatus error={payments.error} onRetry={() => payments.refetch()} />
      ) : (
        <>
          {payments.data.payments.length === 0 ? (
            <p className="text-sm text-muted-foreground">{page > 0 ? 'No more payments.' : 'No payments yet.'}</p>
          ) : (
            <PaymentList businessId={business.id} payments={payments.data.payments} />
          )}
          {(page > 0 || payments.data.hasMore) && (
            <PageButtons
              page={page}
              hasMore={payments.data.hasMore && !payments.isPlaceholderData}
              labels={['Newer', 'Older']}
              onChange={setPage}
            />
          )}
        </>
      )}
    </>
  )
}
