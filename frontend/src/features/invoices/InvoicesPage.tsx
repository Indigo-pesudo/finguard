import { useState } from 'react'
import { Link } from 'react-router'
import { PageButtons } from '@/components/PageButtons'
import { QueryStatus } from '@/components/QueryStatus'
import { useInvoices } from '@/features/invoices/api'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { formatDate } from '@/lib/dates'
import { formatMoney } from '@/lib/money'

export function InvoicesPage() {
  const business = useCurrentBusiness()
  const [page, setPage] = useState(0)
  const invoices = useInvoices(business.id, page)
  return (
    <>
      <div className="mb-6 flex flex-wrap items-center justify-between gap-4">
        <h1 className="text-2xl font-semibold">Invoices</h1>
        {business.role !== 'VIEWER' && (
          <Link to="new" className="text-sm font-medium underline">
            Create an invoice
          </Link>
        )}
      </div>
      {!invoices.data ? (
        <QueryStatus error={invoices.error} onRetry={() => invoices.refetch()} />
      ) : (
        <>
          {invoices.data.invoices.length === 0 ? (
            <p className="text-sm text-muted-foreground">{page > 0 ? 'No more invoices.' : 'No invoices yet.'}</p>
          ) : (
            <ul className="divide-y rounded-lg border">
              {invoices.data.invoices.map((invoice) => (
                <li key={invoice.id}>
                  <Link
                    to={invoice.id}
                    className="flex flex-wrap items-center justify-between gap-x-4 px-4 py-3 text-sm hover:bg-muted"
                  >
                    <span className="min-w-0">
                      <span className="font-medium break-words">{invoice.customerName}</span>
                      <span className="block text-muted-foreground">Draft · {formatDate(invoice.invoiceDate)}</span>
                    </span>
                    <span className="font-medium">{formatMoney(invoice.total)}</span>
                  </Link>
                </li>
              ))}
            </ul>
          )}
          {(page > 0 || invoices.data.hasMore) && (
            <PageButtons
              page={page}
              hasMore={invoices.data.hasMore && !invoices.isPlaceholderData}
              labels={['Newer', 'Older']}
              onChange={setPage}
            />
          )}
        </>
      )}
    </>
  )
}
