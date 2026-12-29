import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { QueryStatus } from '@/components/QueryStatus'
import { useForecast, type Forecast } from '@/features/insights/api'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { formatDate } from '@/lib/dates'
import { formatMoney } from '@/lib/money'
import { cn } from '@/lib/utils'

export function ForecastPage() {
  const business = useCurrentBusiness()
  const forecast = useForecast(business.id)
  const { data } = forecast
  return (
    <>
      <div className="mb-2 flex flex-wrap items-center justify-between gap-4">
        <h1 className="text-2xl font-semibold">Forecast</h1>
        <Link to="balance" className="text-sm font-medium underline">
          Cash balance
        </Link>
      </div>
      <p className="mb-6 max-w-2xl text-sm text-muted-foreground">
        What may come in and go out in the next 13 weeks, from what you have recorded. It is a planning aid, not financial
        advice.
      </p>
      {!data ? (
        <QueryStatus error={forecast.error} onRetry={() => forecast.refetch()} />
      ) : (
        <div className="space-y-10">
          <Cash forecast={data} canEnter={business.role !== 'VIEWER'} />
          <Weeks forecast={data} />
          <Missed businessId={business.id} forecast={data} />
          <Overdue businessId={business.id} forecast={data} />
          <Expected businessId={business.id} forecast={data} />
          <Usual forecast={data} />
          <Assumptions laterDays={data.laterDays} />
        </div>
      )}
    </>
  )
}

function Section({ title, note, children }: { title: string; note?: string; children: ReactNode }) {
  return (
    <section aria-label={title}>
      <h2 className="text-lg font-semibold">{title}</h2>
      {note && <p className="mb-3 max-w-2xl text-sm text-muted-foreground">{note}</p>}
      {children}
    </section>
  )
}

function Cash({ forecast, canEnter }: { forecast: Forecast; canEnter: boolean }) {
  const { cash, lowest, lowestIfLater, laterDays } = forecast
  if (!cash || !lowest || !lowestIfLater) {
    return (
      <p className="rounded-lg border px-4 py-3 text-sm">
        No cash balance was entered, so this shows only what moves, not how much cash there will be.{' '}
        {canEnter && (
          <Link to="balance" className="underline">
            Enter a balance
          </Link>
        )}
      </p>
    )
  }
  const figures = [
    {
      label: 'Cash now',
      amount: cash.now,
      note: `${formatMoney(cash.balance)} at the end of ${formatDate(cash.balanceOn)}, plus ${formatMoney(cash.received)} received and minus ${formatMoney(cash.paid)} paid since`,
    },
    { label: 'Lowest point', amount: lowest.amount, low: lowest.belowZero, note: `At the end of ${formatDate(lowest.weekTo)}` },
    {
      label: `Lowest point if customers pay ${laterDays} days later`,
      amount: lowestIfLater.amount,
      low: lowestIfLater.belowZero,
      note: `At the end of ${formatDate(lowestIfLater.weekTo)}`,
    },
  ]
  return (
    <dl className="grid gap-3 sm:grid-cols-3">
      {figures.map(({ label, amount, low, note }) => (
        <div key={label} className="min-w-0 rounded-lg border px-4 py-3">
          <dt className="text-sm text-muted-foreground">{label}</dt>
          <dd className={cn('text-xl font-semibold break-words', low && 'text-destructive')}>{formatMoney(amount)}</dd>
          {low && <dd className="text-sm font-medium text-destructive">Below zero</dd>}
          <dd className="text-sm">{note}</dd>
        </div>
      ))}
    </dl>
  )
}

const cell = 'px-3 py-2 text-right whitespace-nowrap tabular-nums'

function Weeks({ forecast }: { forecast: Forecast }) {
  const hasCash = forecast.cash !== null
  const columns = [
    'Expected in',
    'Known bills',
    'Recurring',
    'Estimated',
    hasCash ? 'Cash at the end' : 'Difference',
    `If ${forecast.laterDays} days later`,
  ]
  return (
    <Section
      title="Week by week"
      note="A recurring expense counts until its bill for that month is added to it. Without that link, both count."
    >
      {/* Six amounts are too wide for a phone, so the table scrolls by itself. */}
      <div className="overflow-x-auto" tabIndex={0} role="group" aria-label="Table of weeks">
        <table className="w-full text-sm">
          <thead className="border-b text-muted-foreground">
            <tr>
              <th className="py-2 pr-3 text-left font-medium">Week from</th>
              {columns.map((label) => (
                <th key={label} className={`${cell} font-medium`}>
                  {label}
                </th>
              ))}
            </tr>
          </thead>
          <tbody className="divide-y">
            {forecast.weeks.map((week) => (
              <tr key={week.from}>
                <th className="py-2 pr-3 text-left font-normal whitespace-nowrap">{formatDate(week.from)}</th>
                {[week.incoming, week.knownBills, week.recurring, week.estimated].map((amount, index) => (
                  <td key={index} className={cell}>
                    {amount === '0.00' ? '–' : formatMoney(amount)}
                  </td>
                ))}
                {[week.position ?? week.net, week.positionIfLater ?? week.netIfLater].map((amount, index) => (
                  <td
                    key={index}
                    className={cn(
                      cell,
                      index === 0 && 'font-semibold',
                      hasCash && amount.startsWith('-') && 'text-destructive',
                    )}
                  >
                    {formatMoney(amount)}
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </Section>
  )
}

/** A linked name with a note below it, and an amount. */
function Items({ items }: { items: { key: string; to: string; name: string; note: string; amount: string }[] }) {
  return (
    <ul className="divide-y rounded-lg border">
      {items.map(({ key, to, name, note, amount }) => (
        <li key={key}>
          <Link to={to} className="flex flex-wrap items-center justify-between gap-x-4 px-4 py-3 text-sm hover:bg-muted">
            <span className="min-w-0 break-words">
              <span className="font-medium">{name}</span>
              <span className="block text-muted-foreground">{note}</span>
            </span>
            <span className="font-medium">{formatMoney(amount)}</span>
          </Link>
        </li>
      ))}
    </ul>
  )
}

type Props = { businessId: string; forecast: Forecast }

function Missed({ businessId, forecast }: Props) {
  if (forecast.missedExpenses.length === 0) return null
  return (
    <Section
      title="Recurring expenses without a bill"
      note="Their due date has passed, so they count in the first week. If you already recorded one, add it to its recurring expense."
    >
      <Items
        items={forecast.missedExpenses.map((item) => ({
          key: `${item.recurringExpenseId} ${item.dueOn}`,
          to: `/businesses/${businessId}/expenses/recurring/${item.recurringExpenseId}`,
          name: item.description,
          note: `Was due ${formatDate(item.dueOn)}`,
          amount: item.amount,
        }))}
      />
    </Section>
  )
}

function Overdue({ businessId, forecast }: Props) {
  if (forecast.overdueInvoices.length === 0) return null
  return (
    <Section
      title="Overdue invoices, not counted"
      note={`Nobody knows when these ${formatMoney(forecast.overdueTotal)} will come in, so they are not part of the forecast.`}
    >
      <Items
        items={forecast.overdueInvoices.map((item) => ({
          key: item.invoiceId,
          to: `/businesses/${businessId}/invoices/${item.invoiceId}`,
          name: `${item.invoiceNumber} · ${item.customerName}`,
          note: `Was due ${formatDate(item.dueDate)}`,
          amount: item.amount,
        }))}
      />
    </Section>
  )
}

const days = (count: number) => (count === 1 ? '1 day' : `${count} days`)

function reason({ basis, delayDays, customerName }: Forecast['expectedInvoices'][number]) {
  if (basis === 'DUE_DATE') return 'too few paid invoices to know better'
  const who = basis === 'CUSTOMER' ? `${customerName} usually pays` : 'customers usually pay'
  if (delayDays === 0) return `${who} on time`
  return `${who} ${days(Math.abs(delayDays))} ${delayDays > 0 ? 'late' : 'early'}`
}

function Expected({ businessId, forecast }: Props) {
  return (
    <Section title="When invoices are expected" note="Any after the 13 weeks are listed, but not counted.">
      {forecast.expectedInvoices.length === 0 ? (
        <p className="text-sm">No invoices are waiting to be paid on time.</p>
      ) : (
        <Items
          items={forecast.expectedInvoices.map((item) => ({
            key: item.invoiceId,
            to: `/businesses/${businessId}/invoices/${item.invoiceId}`,
            name: `${item.invoiceNumber} · ${item.customerName}`,
            note: `Expected ${formatDate(item.expectedOn)}: due ${formatDate(item.dueDate)}, ${reason(item)}`,
            amount: item.amount,
          }))}
        />
      )}
    </Section>
  )
}

function Usual({ forecast }: { forecast: Forecast }) {
  if (forecast.usualMonths === 0) {
    return (
      <Section title="Estimated spending">
        <p className="text-sm">
          Other spending is not estimated yet, because that needs 3 complete months of paid expenses. The real cash will
          probably be lower than shown.
        </p>
      </Section>
    )
  }
  return (
    <Section
      title="Estimated spending"
      note={`A usual month, from the last ${forecast.usualMonths} complete months and without recurring expenses. What you already paid or recorded for a month is taken off.`}
    >
      {forecast.usualSpending.length === 0 ? (
        <p className="text-sm">No category has spending in a usual month.</p>
      ) : (
        <dl className="grid max-w-md grid-cols-[1fr_auto] gap-x-8 gap-y-2 text-sm">
          {forecast.usualSpending.map(({ categoryName, perMonth }) => (
            <div key={categoryName} className="contents">
              <dt className="break-words">{categoryName}</dt>
              <dd className="text-right font-medium tabular-nums">{formatMoney(perMonth)}</dd>
            </div>
          ))}
        </dl>
      )}
    </Section>
  )
}

function Assumptions({ laterDays }: { laterDays: number }) {
  return (
    <Section title="What this assumes">
      <ul className="mt-2 max-w-2xl list-disc space-y-1 pl-5 text-sm">
        <li>Customers keep paying as they did before. The last column shows all of them paying {laterDays} days later.</li>
        <li>Bills are paid in full when they are due, and overdue ones in the first week.</li>
        <li>Sales you have not invoiced yet are missing, so later weeks may look too low.</li>
        <li>Seasons, loans, tax payments and money you take out are missing, unless you recorded them as expenses.</li>
        <li>If customers deduct TDS that is not recorded yet, less will come in than shown.</li>
      </ul>
    </Section>
  )
}
