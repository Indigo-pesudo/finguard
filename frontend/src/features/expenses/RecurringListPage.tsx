import { Link } from 'react-router'
import { QueryStatus } from '@/components/QueryStatus'
import { useRecurringExpenses } from '@/features/expenses/api'
import { frequencyLabels } from '@/features/expenses/labels'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { formatDate } from '@/lib/dates'
import { formatMoney } from '@/lib/money'

export function RecurringListPage() {
  const business = useCurrentBusiness()
  const recurring = useRecurringExpenses(business.id)
  return (
    <>
      <Link to={`/businesses/${business.id}/expenses`} className="mb-4 inline-block text-sm underline">
        All expenses
      </Link>
      <div className="mb-2 flex flex-wrap items-center justify-between gap-4">
        <h1 className="text-2xl font-semibold">Recurring expenses</h1>
        {business.role !== 'VIEWER' && (
          <Link to="new" className="text-sm font-medium underline">
            Add a recurring expense
          </Link>
        )}
      </div>
      <p className="mb-6 max-w-2xl text-sm text-muted-foreground">
        Costs that come back, such as rent. This is only a plan: FinGuard does not record or pay the bills for you.
      </p>
      {!recurring.data ? (
        <QueryStatus error={recurring.error} onRetry={() => recurring.refetch()} />
      ) : recurring.data.length === 0 ? (
        <p className="text-sm text-muted-foreground">No recurring expenses yet.</p>
      ) : (
        <ul className="divide-y rounded-lg border">
          {recurring.data.map((item) => (
            <li key={item.id}>
              <Link
                to={item.id}
                className="flex flex-wrap items-center justify-between gap-x-4 px-4 py-3 text-sm hover:bg-muted"
              >
                <span className="min-w-0 break-words">
                  <span className="font-medium">{item.description}</span>
                  <span className="block text-muted-foreground">
                    {[
                      frequencyLabels[item.frequency],
                      item.nextDueOn ? `Next due ${formatDate(item.nextDueOn)}` : 'Nothing more due',
                      item.categoryName,
                      item.vendorName,
                    ]
                      .filter(Boolean)
                      .join(' · ')}
                  </span>
                </span>
                <span className="font-medium">{formatMoney(item.amount)}</span>
              </Link>
            </li>
          ))}
        </ul>
      )}
    </>
  )
}
