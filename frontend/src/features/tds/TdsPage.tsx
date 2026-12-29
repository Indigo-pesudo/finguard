import { useState } from 'react'
import { Link } from 'react-router'
import { SelectField } from '@/components/FormField'
import { PageButtons } from '@/components/PageButtons'
import { QueryStatus } from '@/components/QueryStatus'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { useTdsYear } from '@/features/tds/api'
import { formatDate, todayInIndia } from '@/lib/dates'
import { formatMoney } from '@/lib/money'
import { cn } from '@/lib/utils'

const YEARS_LISTED = 10

/** The year in which the current financial year started, in April. */
function currentFinancialYear() {
  const [year = 0, month = 0] = todayInIndia().split('-').map(Number)
  return month < 4 ? year - 1 : year
}

export function TdsPage() {
  const business = useCurrentBusiness()
  const [current] = useState(currentFinancialYear)
  const [year, setYear] = useState(current)
  const [page, setPage] = useState(0)
  const tds = useTdsYear(business.id, year, page)
  return (
    <>
      <Link to={`/businesses/${business.id}/payments`} className="mb-4 inline-block text-sm underline">
        All payments
      </Link>
      <h1 className="mb-2 text-2xl font-semibold">Tax deducted by customers (TDS)</h1>
      <p className="mb-6 max-w-2xl text-sm text-muted-foreground">
        What you recorded, to compare with your tax records. It is not a tax return. A deduction counts in the year of
        the date you entered, which can differ from the customer's.
      </p>
      <div className="mb-6 max-w-48">
        <SelectField
          label="Financial year"
          value={year}
          onChange={(event) => {
            setYear(Number(event.target.value))
            setPage(0)
          }}
        >
          {Array.from({ length: YEARS_LISTED }, (_, index) => current - index).map((start) => (
            <option key={start} value={start}>
              {start}-{String(start + 1).slice(2)}
            </option>
          ))}
        </SelectField>
      </div>
      {!tds.data ? (
        <QueryStatus error={tds.error} onRetry={() => tds.refetch()} />
      ) : tds.data.deductions.length === 0 && page === 0 ? (
        <p className="text-sm text-muted-foreground">No TDS recorded for this year.</p>
      ) : (
        <>
          <table className="mb-8 w-full max-w-md text-sm">
            <thead>
              <tr className="border-b text-left text-muted-foreground [&>th]:py-2 [&>th]:font-medium">
                <th>Customer</th>
                <th className="text-right">TDS</th>
              </tr>
            </thead>
            <tbody>
              {tds.data.customers.map((customer) => (
                <tr key={customer.customerId} className="border-b [&>td]:py-2">
                  <td className="break-words">{customer.customerName}</td>
                  <td className="text-right">{formatMoney(customer.total)}</td>
                </tr>
              ))}
            </tbody>
            <tfoot>
              <tr className="font-semibold [&>td]:py-2">
                <td>Total</td>
                <td className="text-right">{formatMoney(tds.data.total)}</td>
              </tr>
            </tfoot>
          </table>
          <h2 className="mb-2 text-lg font-semibold">Entries</h2>
          <ul className="divide-y rounded-lg border">
            {tds.data.deductions.map((item) => (
              <li key={item.id}>
                <Link
                  to={`/businesses/${business.id}/invoices/${item.invoiceId}`}
                  className="flex flex-wrap items-center justify-between gap-x-4 px-4 py-3 text-sm hover:bg-muted"
                >
                  <span className="min-w-0 break-words">
                    <span className="block font-medium">{item.customerName}</span>
                    <span className="text-muted-foreground">
                      {[item.reversal && 'Reversed', formatDate(item.deductedOn), item.invoiceNumber]
                        .filter(Boolean)
                        .join(' · ')}
                    </span>
                  </span>
                  <span className={cn('font-medium', item.reversal && 'line-through')}>{formatMoney(item.amount)}</span>
                </Link>
              </li>
            ))}
          </ul>
          {(page > 0 || tds.data.hasMore) && (
            <PageButtons page={page} hasMore={tds.data.hasMore} labels={['Newer', 'Older']} onChange={setPage} />
          )}
        </>
      )}
    </>
  )
}
