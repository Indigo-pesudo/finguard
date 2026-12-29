import { useState } from 'react'
import { Link } from 'react-router'
import { PageButtons } from '@/components/PageButtons'
import { QueryStatus } from '@/components/QueryStatus'
import { useExpenses } from '@/features/expenses/api'
import { expenseLabel, filterLabels } from '@/features/expenses/labels'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { formatDate } from '@/lib/dates'
import { formatMoney } from '@/lib/money'
import { cn } from '@/lib/utils'

export function ExpensesPage() {
  const business = useCurrentBusiness()
  const [page, setPage] = useState(0)
  const [status, setStatus] = useState('')
  const expenses = useExpenses(business.id, status, page)
  return (
    <>
      <div className="mb-6 flex flex-wrap items-center justify-between gap-4">
        <h1 className="text-2xl font-semibold">Expenses</h1>
        <div className="flex flex-wrap gap-x-4 gap-y-2 text-sm font-medium">
          <Link to="categories" className="underline">
            Categories
          </Link>
          <Link to="budgets" className="underline">
            Budgets
          </Link>
          <Link to="recurring" className="underline">
            Recurring expenses
          </Link>
          {business.role !== 'VIEWER' && (
            <>
              <Link to="import" className="underline">
                Import expenses
              </Link>
              <Link to="new" className="underline">
                Record an expense
              </Link>
            </>
          )}
        </div>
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
      {!expenses.data ? (
        <QueryStatus error={expenses.error} onRetry={() => expenses.refetch()} />
      ) : (
        <>
          {expenses.data.expenses.length === 0 ? (
            <p className="text-sm text-muted-foreground">
              {page > 0 ? 'No more expenses.' : status ? 'No expenses with this status.' : 'No expenses yet.'}
            </p>
          ) : (
            <ul className="divide-y rounded-lg border">
              {expenses.data.expenses.map((expense) => (
                <li key={expense.id}>
                  <Link
                    to={expense.id}
                    className="flex flex-wrap items-center justify-between gap-x-4 px-4 py-3 text-sm hover:bg-muted"
                  >
                    <span className="min-w-0 break-words">
                      <span className="font-medium">{expense.description}</span>
                      <span className="block text-muted-foreground">
                        {[
                          expenseLabel(expense),
                          expense.categoryName,
                          expense.vendorName,
                          formatDate(expense.expenseDate),
                        ]
                          .filter(Boolean)
                          .join(' · ')}
                      </span>
                    </span>
                    <span className={cn('font-medium', expense.status === 'VOID' && 'line-through')}>
                      {formatMoney(expense.amount)}
                    </span>
                  </Link>
                </li>
              ))}
            </ul>
          )}
          {(page > 0 || expenses.data.hasMore) && (
            <PageButtons
              page={page}
              hasMore={expenses.data.hasMore && !expenses.isPlaceholderData}
              labels={['Newer', 'Older']}
              onChange={setPage}
            />
          )}
        </>
      )}
    </>
  )
}
