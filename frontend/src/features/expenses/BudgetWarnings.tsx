import { useState } from 'react'
import { Link } from 'react-router'
import { useBudgets } from '@/features/expenses/api'
import { leftText } from '@/features/expenses/labels'
import { formatMonth, todayInIndia } from '@/lib/dates'
import { formatMoney } from '@/lib/money'

/** On the dashboard, only when something needs attention. A problem here stays quiet, as for OpenAlerts. */
export function BudgetWarnings({ businessId }: { businessId: string }) {
  const [month] = useState(() => `${todayInIndia().slice(0, 7)}-01`)
  const { data } = useBudgets(businessId, month)
  const close = data?.categories.filter(({ level }) => level === 'NEAR' || level === 'OVER') ?? []
  if (close.length === 0) return null
  return (
    <section aria-label="Budgets" className="mt-6 max-w-2xl rounded-lg border px-4 py-3 text-sm">
      <h2 className="mb-1 font-semibold">Close to or over a limit in {formatMonth(month)}</h2>
      <ul>
        {close.map(({ categoryId, categoryName, spent, limit, left }) => (
          <li key={categoryId} className="break-words">
            {categoryName}: {formatMoney(spent)} of {formatMoney(limit ?? '0')} · {leftText(left ?? '0')}
          </li>
        ))}
      </ul>
      <Link to={`/businesses/${businessId}/expenses/budgets`} className="mt-1 inline-block font-medium underline">
        Budgets
      </Link>
    </section>
  )
}
