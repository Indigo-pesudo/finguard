import { useState, type ReactNode } from 'react'
import { Link } from 'react-router'
import { PageButtons } from '@/components/PageButtons'
import { QueryStatus } from '@/components/QueryStatus'
import { BudgetWarnings } from '@/features/expenses/BudgetWarnings'
import { OpenAlerts } from '@/features/insights/OpenAlerts'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { useAging, useCorrections, useSpending, useSummary, type AgingAmounts } from '@/features/reports/api'
import { PeriodPicker } from '@/features/reports/PeriodPicker'
import { formatDate, formatMoment, todayInIndia } from '@/lib/dates'
import { formErrors } from '@/lib/formErrors'
import { formatMoney } from '@/lib/money'
import { periodOf, type Period } from '@/lib/periods'

type Props = { businessId: string; period: Period }

export function DashboardPage() {
  const business = useCurrentBusiness()
  const [period, setPeriod] = useState(() => periodOf('THIS_MONTH', todayInIndia()))
  const props = { businessId: business.id, period }
  return (
    <>
      <h1 className="mb-4 text-2xl font-semibold">Dashboard</h1>
      <PeriodPicker value={period} onChange={setPeriod} />
      <OpenAlerts businessId={business.id} />
      <BudgetWarnings businessId={business.id} />
      <div className="mt-8 space-y-10">
        <Summary {...props} />
        <Aging businessId={business.id} />
        <Spending {...props} />
        {/* The key starts again at the first page for another period. */}
        <Corrections key={`${period.from} ${period.to}`} {...props} />
      </div>
    </>
  )
}

const dates = ({ from, to }: Period) => `${formatDate(from)} to ${formatDate(to)}`

function Section({ title, note, children }: { title: string; note: string; children: ReactNode }) {
  return (
    <section aria-label={title}>
      <h2 className="text-lg font-semibold">{title}</h2>
      <p className="mb-3 text-sm text-muted-foreground">{note}</p>
      {children}
    </section>
  )
}

/** A wrong period is an error in a field, which has no place of its own here. */
function ReportStatus({ error, refetch }: { error: Error | null; refetch: () => unknown }) {
  const { form, fields } = formErrors(error)
  return <QueryStatus error={error && new Error(form ?? Object.values(fields)[0])} onRetry={refetch} />
}

function Figure({ label, amount, note }: { label: string; amount: string; note?: string }) {
  return (
    <div className="min-w-0 rounded-lg border px-4 py-3">
      <dt className="text-sm text-muted-foreground">{label}</dt>
      <dd className="text-xl font-semibold break-words">{formatMoney(amount)}</dd>
      {note && <dd className="text-sm">{note}</dd>}
    </div>
  )
}

function Summary({ businessId, period }: Props) {
  const { data, error, refetch } = useSummary(businessId, period)
  if (!data) return <ReportStatus error={error} refetch={refetch} />
  return (
    <>
      <Section title="Money in and out" note={`${dates(period)}, by payment date.`}>
        <dl className="grid gap-3 sm:grid-cols-3">
          <Figure label="Received from customers" amount={data.moneyIn} />
          <Figure label="Paid for expenses" amount={data.moneyOut} />
          <Figure label="Difference" amount={data.difference} />
        </dl>
      </Section>
      <Section title="Still open" note={`Today, ${formatDate(data.asOf)}, whatever the period.`}>
        <dl className="grid gap-3 sm:grid-cols-2">
          <Figure
            label="Customers owe you"
            amount={data.owedToYou}
            note={`${formatMoney(data.owedToYouOverdue)} of it is overdue`}
          />
          <Figure label="You still have to pay" amount={data.youOwe} note={`${formatMoney(data.youOweOverdue)} of it is overdue`} />
        </dl>
      </Section>
    </>
  )
}

const cell = 'px-3 py-2 text-right whitespace-nowrap tabular-nums'

function Spending({ businessId, period }: Props) {
  const { data, error, refetch } = useSpending(businessId, period)
  return (
    <Section
      title="Spending by category"
      note={`${dates(period)}, by expense date, whether paid or not. So it can differ from the money paid out.`}
    >
      {!data ? (
        <ReportStatus error={error} refetch={refetch} />
      ) : data.categories.length === 0 ? (
        <p className="text-sm">No expenses in this period.</p>
      ) : (
        <table className="w-full max-w-md text-sm">
          <thead className="border-b text-muted-foreground">
            <tr>
              <th className="py-2 pr-3 text-left font-medium">Category</th>
              <th className={`${cell} font-medium`}>Amount</th>
            </tr>
          </thead>
          <tbody className="divide-y">
            {data.categories.map((category) => (
              <tr key={category.categoryId}>
                <td className="py-2 pr-3 break-words">{category.categoryName}</td>
                <td className={cell}>{formatMoney(category.amount)}</td>
              </tr>
            ))}
          </tbody>
          <tfoot className="border-t font-semibold">
            <tr>
              <th className="py-2 pr-3 text-left">Total</th>
              <td className={cell}>{formatMoney(data.total)}</td>
            </tr>
          </tfoot>
        </table>
      )}
    </Section>
  )
}

function Corrections({ businessId, period }: Props) {
  const [page, setPage] = useState(0)
  const { data, error, refetch } = useCorrections(businessId, period, page)
  return (
    <Section
      title="Corrections"
      note={`Payments dated ${dates(period)} that were reversed later. They no longer count above.`}
    >
      {!data ? (
        <ReportStatus error={error} refetch={refetch} />
      ) : (
        <>
          {data.corrections.length === 0 ? (
            <p className="text-sm">{page > 0 ? 'No more corrections.' : 'No corrections in this period.'}</p>
          ) : (
            <ul className="divide-y rounded-lg border">
              {data.corrections.map((item, index) => {
                const isPayment = item.type === 'CUSTOMER_PAYMENT'
                return (
                  <li key={index}>
                    <Link
                      to={`/businesses/${businessId}/${isPayment ? 'payments' : 'expenses'}/${item.recordId}`}
                      className="flex flex-wrap items-center justify-between gap-x-4 px-4 py-3 text-sm hover:bg-muted"
                    >
                      <span className="min-w-0 break-words">
                        <span className="font-medium">{item.name}</span>
                        <span className="block text-muted-foreground">
                          {isPayment ? 'Received' : 'Paid'} {formatDate(item.paidOn)} · Reversed{' '}
                          {formatMoment(item.correctedAt)} · {item.reason}
                        </span>
                      </span>
                      <span className="font-medium line-through">{formatMoney(item.amount)}</span>
                    </Link>
                  </li>
                )
              })}
            </ul>
          )}
          {(page > 0 || data.hasMore) && (
            <PageButtons page={page} hasMore={data.hasMore} labels={['Newer', 'Older']} onChange={setPage} />
          )}
        </>
      )}
    </Section>
  )
}

const agingColumns: [keyof AgingAmounts, string][] = [
  ['notDue', 'Not due'],
  ['days1To30', '1–30 days late'],
  ['days31To60', '31–60 days'],
  ['days61To90', '61–90 days'],
  ['over90', 'Over 90 days'],
  ['total', 'Total'],
]

function Aging({ businessId }: { businessId: string }) {
  const { data, error, refetch } = useAging(businessId)
  return (
    <Section
      title="Who owes you"
      note="Unpaid amounts today, by days after the due date. Tax (TDS) that a customer deducted is owed until you record it."
    >
      {!data ? (
        <ReportStatus error={error} refetch={refetch} />
      ) : data.customers.length === 0 ? (
        <p className="text-sm">Nobody owes you anything.</p>
      ) : (
        // Six amounts are too wide for a phone, so the table scrolls by itself.
        <div className="overflow-x-auto" tabIndex={0} role="group" aria-label="Table of unpaid amounts">
          <table className="w-full text-sm">
            <thead className="border-b text-muted-foreground">
              <tr>
                <th className="py-2 pr-3 text-left font-medium">Customer</th>
                {agingColumns.map(([key, label]) => (
                  <th key={key} className={`${cell} font-medium`}>
                    {label}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody className="divide-y">
              {data.customers.map((customer) => (
                <AgingRow key={customer.customerId} name={customer.customerName} amounts={customer.amounts} />
              ))}
            </tbody>
            <tfoot className="border-t font-semibold">
              <AgingRow name="Total" amounts={data.total} />
            </tfoot>
          </table>
        </div>
      )}
    </Section>
  )
}

function AgingRow({ name, amounts }: { name: string; amounts: AgingAmounts }) {
  return (
    <tr>
      <th className="min-w-32 py-2 pr-3 text-left [font-weight:inherit] break-words">{name}</th>
      {agingColumns.map(([key]) => (
        <td key={key} className={cell}>
          {amounts[key] === '0.00' ? '–' : formatMoney(amounts[key])}
        </td>
      ))}
    </tr>
  )
}
