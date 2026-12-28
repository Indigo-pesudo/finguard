import { useState } from 'react'
import { Link } from 'react-router'
import { PageButtons } from '@/components/PageButtons'
import { QueryStatus } from '@/components/QueryStatus'
import { useInvoices } from '@/features/invoices/api'
import { balanceLabel, filterLabels, statusLabels } from '@/features/invoices/labels'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { formatDate } from '@/lib/dates'
import { formatMoney } from '@/lib/money'
import { cn } from '@/lib/utils'

export function InvoicesPage() {
  const business = useCurrentBusiness()
  const [page, setPage] = useState(0)
  const [status, setStatus] = useState('')
  const invoices = useInvoices(business.id, status, page)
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
      <select
        aria-label="Status"
        className="mb-4 h-9 rounded-lg border border-input bg-background px-3 text-sm"
        value={status}
        onChange={(event) => {
          setStatus(event.target.value)
          setPage(0)
        }}
      >
        <option value="">All statuses</option>
        {Object.entries(filterLabels).map(([value, label]) => (
          <option key={value} value={value}>
            {label}
          </option>
        ))}
      </select>
      {!invoices.data ? (
        <QueryStatus error={invoices.error} onRetry={() => invoices.refetch()} />
      ) : (
        <>
          {invoices.data.invoices.length === 0 ? (
            <p className="text-sm text-muted-foreground">
              {page > 0 ? 'No more invoices.' : status ? 'No invoices with this status.' : 'No invoices yet.'}
            </p>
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
                      <span className="block text-muted-foreground">
                        {[
                          invoice.balance ? balanceLabel(invoice.balance) : statusLabels[invoice.status],
                          invoice.invoiceNumber,
                          formatDate(invoice.invoiceDate),
                        ]
                          .filter(Boolean)
                          .join(' · ')}
                      </span>
                    </span>
                    <span className={cn('text-right font-medium', invoice.status === 'VOID' && 'line-through')}>
                      {formatMoney(invoice.total)}
                      {invoice.balance?.status === 'PARTLY_PAID' && (
                        <span className="block font-normal text-muted-foreground">
                          {formatMoney(invoice.balance.outstanding)} owed
                        </span>
                      )}
                    </span>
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
