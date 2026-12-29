import { useState } from 'react'
import { PageButtons } from '@/components/PageButtons'
import { QueryStatus } from '@/components/QueryStatus'
import { frequencyLabels } from '@/features/expenses/labels'
import { useAuditEvents, useStates } from '@/features/organizations/api'
import { actionLabels, fieldLabels, gstStatusLabels, roleLabels, treatmentLabels } from '@/features/organizations/labels'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { methodLabels } from '@/features/payments/labels'
import { formatDate, formatMoment, formatMonth } from '@/lib/dates'
import { formatMoney } from '@/lib/money'

const yesNo = { true: 'yes', false: 'no' }
const valueLabels: Record<string, Record<string, string>> = {
  role: roleLabels,
  gstStatus: gstStatusLabels,
  roundOffEnabled: { true: 'on', false: 'off' },
  customer: yesNo,
  vendor: yesNo,
  treatment: treatmentLabels,
  method: methodLabels,
  frequency: frequencyLabels,
}
const dateFields = ['effectiveFrom', 'effectiveTo', 'invoiceDate', 'dueDate', 'paidOn', 'expenseDate', 'firstDueOn', 'endsOn', 'balanceOn']
const moneyFields = ['roundOffAmount', 'total', 'amount', 'expenseAmount', 'increaseMinAmount', 'cashBalance']

export function ActivityPage() {
  const business = useCurrentBusiness()
  const [page, setPage] = useState(0)
  const events = useAuditEvents(business.id, page)
  const states = useStates()

  function show(field: string, value: unknown) {
    if (value === null || value === undefined) return 'none'
    const text = String(value)
    if (dateFields.includes(field)) return formatDate(text)
    if (field === 'recurringPeriod') return formatMonth(text)
    if (moneyFields.includes(field)) return formatMoney(text)
    if (field === 'stateCode' || field === 'placeOfSupply') return states.data?.find((state) => state.code === text)?.name ?? text
    return valueLabels[field]?.[text] ?? text
  }

  return (
    <>
      <h1 className="mb-6 text-2xl font-semibold">Activity</h1>
      {!events.data ? (
        <QueryStatus error={events.error} onRetry={() => events.refetch()} />
      ) : (
        <>
          <ol className="divide-y rounded-lg border">
            {events.data.events.map((event) => (
              <li key={event.id} className="px-4 py-3 text-sm">
                <div className="flex flex-wrap justify-between gap-x-4">
                  <span>
                    <span className="font-medium">{event.actorName}</span>
                    {' · '}
                    {actionLabels[event.action] ?? event.action}
                  </span>
                  <time dateTime={event.occurredAt} className="text-muted-foreground">
                    {formatMoment(event.occurredAt)}
                  </time>
                </div>
                <ul className="mt-1 break-words text-muted-foreground">
                  {Object.entries(event.changes)
                    .filter(([, change]) => change.before !== null || change.after !== null)
                    .map(([field, { before, after }]) => (
                      <li key={field} className="whitespace-pre-line">
                        {fieldLabels[field] ?? field}:{' '}
                        {before === null || before === after
                          ? show(field, after)
                          : `${show(field, before)} → ${show(field, after)}`}
                      </li>
                    ))}
                </ul>
              </li>
            ))}
          </ol>
          <PageButtons
            page={page}
            hasMore={events.data.hasMore && !events.isPlaceholderData}
            labels={['Newer', 'Older']}
            onChange={setPage}
          />
        </>
      )}
    </>
  )
}
