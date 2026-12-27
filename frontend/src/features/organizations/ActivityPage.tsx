import { useState } from 'react'
import { QueryStatus } from '@/components/QueryStatus'
import { Button } from '@/components/ui/button'
import { useAuditEvents, useStates } from '@/features/organizations/api'
import { actionLabels, fieldLabels, gstStatusLabels, roleLabels } from '@/features/organizations/labels'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { formatMoment } from '@/lib/dates'

const valueLabels: Record<string, Record<string, string>> = { role: roleLabels, gstStatus: gstStatusLabels }

export function ActivityPage() {
  const business = useCurrentBusiness()
  const [page, setPage] = useState(0)
  const events = useAuditEvents(business.id, page)
  const states = useStates()

  function show(field: string, value: unknown) {
    if (value === null || value === undefined) return 'none'
    if (typeof value === 'boolean') return value ? 'on' : 'off'
    const text = String(value)
    if (field === 'stateCode') return states.data?.find((state) => state.code === text)?.name ?? text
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
                      <li key={field}>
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
          <div className="mt-4 flex gap-2">
            <Button variant="outline" disabled={page === 0} onClick={() => setPage(page - 1)}>
              Newer
            </Button>
            <Button
              variant="outline"
              disabled={!events.data.hasMore || events.isPlaceholderData}
              onClick={() => setPage(page + 1)}
            >
              Older
            </Button>
          </div>
        </>
      )}
    </>
  )
}
