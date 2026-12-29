import { useState } from 'react'
import { Link } from 'react-router'
import { PageButtons } from '@/components/PageButtons'
import { QueryStatus } from '@/components/QueryStatus'
import { Button } from '@/components/ui/button'
import { useAlerts, useCheckAlerts, useDismissAlert, type Alert, type AlertStatus } from '@/features/insights/api'
import { alertStatusLabels, ruleLabels } from '@/features/insights/labels'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { formatMoment } from '@/lib/dates'

export function AlertsPage() {
  const business = useCurrentBusiness()
  const [status, setStatus] = useState<AlertStatus>('OPEN')
  const [page, setPage] = useState(0)
  const alerts = useAlerts(business.id, status, page)
  const check = useCheckAlerts(business.id)
  const dismiss = useDismissAlert(business.id)
  const canManage = business.role !== 'VIEWER'
  const error = check.error ?? dismiss.error
  return (
    <>
      <div className="mb-2 flex flex-wrap items-center justify-between gap-4">
        <h1 className="text-2xl font-semibold">Alerts</h1>
        <div className="flex items-center gap-4 text-sm font-medium">
          <Link to="limits" className="underline">
            Alert limits
          </Link>
          {canManage && (
            <Button
              disabled={check.isPending}
              onClick={() => {
                dismiss.reset()
                check.mutate(undefined, { onSuccess: () => setPage(0) })
              }}
            >
              {check.isPending ? 'Checking…' : 'Check now'}
            </Button>
          )}
        </div>
      </div>
      <p className="mb-6 max-w-2xl text-sm text-muted-foreground">
        Things that look unusual or are overdue. They are hints, and never change your records. FinGuard checks once a
        day while it is running, so changes since the last check are not included.
      </p>
      {error && (
        <p role="alert" className="mb-4 text-sm text-destructive">
          {error.message}
        </p>
      )}
      {check.data && !error && (
        <p role="status" className="mb-4 text-sm">
          Checked. New alerts: {check.data.raised}. Resolved: {check.data.resolved}.
        </p>
      )}
      <select
        aria-label="Status"
        className="mb-4 h-9 rounded-lg border border-input bg-background px-3 text-sm"
        value={status}
        onChange={(event) => {
          setStatus(event.target.value as AlertStatus)
          setPage(0)
        }}
      >
        {Object.entries(alertStatusLabels).map(([value, label]) => (
          <option key={value} value={value}>
            {label}
          </option>
        ))}
      </select>
      {!alerts.data ? (
        <QueryStatus error={alerts.error} onRetry={() => alerts.refetch()} />
      ) : (
        <>
          <p className="mb-3 text-sm text-muted-foreground">
            {alerts.data.lastCheckedAt ? `Last checked ${formatMoment(alerts.data.lastCheckedAt)}.` : 'Not checked yet.'}
          </p>
          {alerts.data.alerts.length === 0 ? (
            <p className="text-sm">
              {page > 0 ? 'No more alerts.' : `No ${alertStatusLabels[status].toLowerCase()} alerts.`}
            </p>
          ) : (
            <ul className="divide-y rounded-lg border">
              {alerts.data.alerts.map((alert) => (
                <li key={alert.id} className="flex flex-wrap items-start gap-x-4 gap-y-2 px-4 py-3 text-sm">
                  <div className="min-w-0 flex-1 basis-64 break-words">
                    <div className="font-medium">{ruleLabels[alert.rule]}</div>
                    <p>{alert.message}</p>
                    {alert.rule === 'OVERDUE_INVOICE' && (
                      <p className="text-muted-foreground">If the customer deducted tax (TDS), record it on the invoice.</p>
                    )}
                    <div className="mt-1 flex flex-wrap gap-x-4">
                      {links(alert).map(([to, label]) => (
                        <Link key={label} to={`/businesses/${business.id}/${to}`} className="underline">
                          {label}
                        </Link>
                      ))}
                    </div>
                  </div>
                  {canManage && alert.status === 'OPEN' && (
                    <Button
                      variant="outline"
                      aria-label={`Dismiss: ${alert.message}`}
                      disabled={dismiss.isPending}
                      onClick={() => {
                        if (window.confirm('Dismiss this alert? It only comes back if the facts change.')) {
                          check.reset()
                          dismiss.mutate(alert.id)
                        }
                      }}
                    >
                      Dismiss
                    </Button>
                  )}
                </li>
              ))}
            </ul>
          )}
          {(page > 0 || alerts.data.hasMore) && (
            <PageButtons
              page={page}
              hasMore={alerts.data.hasMore && !alerts.isPlaceholderData}
              labels={['Newer', 'Older']}
              onChange={setPage}
            />
          )}
        </>
      )}
    </>
  )
}

/** Where to look, as an address inside the business and its text. */
function links({ rule, recordType, recordId, otherRecordId }: Alert): [string, string][] {
  switch (recordType) {
    case 'INVOICE':
      return [[`invoices/${recordId}`, 'Open the invoice']]
    case 'CONTACT':
      return [[`contacts/${recordId}`, 'Open the customer']]
    case 'EXPENSE_CATEGORY':
      return rule === 'BUDGET_NEAR' || rule === 'BUDGET_OVER'
        ? [['expenses/budgets', 'Open the budgets']]
        : [['expenses', 'Open the expenses']]
    case 'EXPENSE':
      return otherRecordId
        ? [
            [`expenses/${otherRecordId}`, 'Open the first expense'],
            [`expenses/${recordId}`, 'Open the second expense'],
          ]
        : [[`expenses/${recordId}`, 'Open the expense']]
  }
}
