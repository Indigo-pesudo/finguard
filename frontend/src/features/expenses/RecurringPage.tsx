import { useState, type ReactNode } from 'react'
import { Link, useParams } from 'react-router'
import { QueryStatus } from '@/components/QueryStatus'
import { Button } from '@/components/ui/button'
import {
  useLinkExpense,
  useRecurringBills,
  useRecurringExpense,
  useUpdateRecurringExpense,
  type Expense,
  type RecurringExpense,
} from '@/features/expenses/api'
import { expenseLabel, frequencyLabels } from '@/features/expenses/labels'
import { RecurringForm } from '@/features/expenses/RecurringForm'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { formatDate, formatMonth } from '@/lib/dates'
import { formErrors } from '@/lib/formErrors'
import { formatMoney } from '@/lib/money'

export function RecurringPage() {
  const business = useCurrentBusiness()
  const { recurringId = '' } = useParams()
  const recurring = useRecurringExpense(business.id, recurringId)
  const [editing, setEditing] = useState(false)
  if (!recurring.data) return <QueryStatus error={recurring.error} onRetry={() => recurring.refetch()} />
  const canEdit = business.role !== 'VIEWER'
  return (
    <>
      <Link to={`/businesses/${business.id}/expenses/recurring`} className="mb-4 inline-block text-sm underline">
        All recurring expenses
      </Link>
      <h1 className="mb-4 text-2xl font-semibold break-words">{recurring.data.description}</h1>
      {editing ? (
        <>
          <EditRecurring businessId={business.id} recurring={recurring.data} onDone={() => setEditing(false)} />
          <Button variant="ghost" className="mt-3" onClick={() => setEditing(false)}>
            Cancel
          </Button>
        </>
      ) : (
        <>
          <Facts recurring={recurring.data} />
          {canEdit && (
            <Button size="lg" variant="outline" onClick={() => setEditing(true)}>
              Edit
            </Button>
          )}
        </>
      )}
      <Bills businessId={business.id} recurringId={recurringId} canEdit={canEdit} />
    </>
  )
}

function Facts({ recurring }: { recurring: RecurringExpense }) {
  const facts = [
    ['Expected amount', formatMoney(recurring.amount)],
    ['How often', frequencyLabels[recurring.frequency]],
    ['Next due', recurring.nextDueOn ? formatDate(recurring.nextDueOn) : 'Nothing more due'],
    ['Last day', recurring.endsOn ? formatDate(recurring.endsOn) : 'None'],
    ['Category', recurring.categoryName],
    ['Vendor', recurring.vendorName ?? 'None'],
  ]
  return (
    <dl className="mb-6 flex flex-wrap gap-x-10 gap-y-2 text-sm">
      {facts.map(([label, value]) => (
        <div key={label} className="min-w-0">
          <dt className="text-muted-foreground">{label}</dt>
          <dd className="font-medium break-words">{value}</dd>
        </div>
      ))}
    </dl>
  )
}

function EditRecurring({
  businessId,
  recurring,
  onDone,
}: {
  businessId: string
  recurring: RecurringExpense
  onDone: () => void
}) {
  // What this form started from, as for an expense: a background refresh must not replace it.
  const [original] = useState(recurring)
  const update = useUpdateRecurringExpense(businessId, recurring.id)
  return (
    <RecurringForm
      businessId={businessId}
      initial={original}
      submitLabel="Save changes"
      pending={update.isPending}
      error={update.error}
      onSubmit={(details) => update.mutate({ version: original.version, details }, { onSuccess: onDone })}
    />
  )
}

/** The user confirms which past expenses belong to it. Nothing is linked by itself. */
function Bills({ businessId, recurringId, canEdit }: { businessId: string; recurringId: string; canEdit: boolean }) {
  const bills = useRecurringBills(businessId, recurringId)
  const link = useLinkExpense(businessId)
  if (!bills.data) return <QueryStatus error={bills.error} onRetry={() => bills.refetch()} />
  const { form, fields } = formErrors(link.error)
  const { linked, suggested } = bills.data
  const button = (expense: Expense, label: string, recurring: { recurringExpenseId: string; period: null } | null) =>
    canEdit && (
      <Button
        variant="outline"
        aria-label={`${label}: ${expense.description}, ${formatDate(expense.expenseDate)}`}
        disabled={link.isPending}
        onClick={() => link.mutate({ id: expense.id, version: expense.version, recurring })}
      >
        {label}
      </Button>
    )
  return (
    <section className="mt-10">
      <h2 className="mb-1 text-lg font-semibold">Its bills</h2>
      <p className="mb-3 text-sm text-muted-foreground">From the last 12 months, by the month they are for.</p>
      {link.error && (
        <p role="alert" className="mb-3 text-sm text-destructive">
          {form ?? Object.values(fields)[0]}
        </p>
      )}
      {linked.length === 0 ? (
        <p className="text-sm">No bills yet.</p>
      ) : (
        <BillList
          businessId={businessId}
          bills={linked}
          note={(expense) => expense.recurring && formatMonth(expense.recurring.period)}
          action={(expense) => button(expense, 'Remove', null)}
        />
      )}
      {canEdit && suggested.length > 0 && (
        <>
          <h2 className="mt-8 mb-1 text-lg font-semibold">Do these belong to it?</h2>
          <p className="mb-3 max-w-2xl text-sm text-muted-foreground">
            Expenses that look alike. Adding one takes the month it was due. For another month, open the expense.
          </p>
          <BillList
            businessId={businessId}
            bills={suggested}
            note={(expense) => `Due ${formatDate(expense.dueDate)}`}
            action={(expense) => button(expense, 'Add', { recurringExpenseId: recurringId, period: null })}
          />
        </>
      )}
    </section>
  )
}

function BillList({
  businessId,
  bills,
  note,
  action,
}: {
  businessId: string
  bills: Expense[]
  note: (expense: Expense) => ReactNode
  action: (expense: Expense) => ReactNode
}) {
  return (
    <ul className="divide-y rounded-lg border">
      {bills.map((expense) => (
        <li key={expense.id} className="flex min-h-13 flex-wrap items-center gap-x-4 gap-y-1 px-4 py-2 text-sm">
          <span className="min-w-0 flex-1 break-words">
            <Link to={`/businesses/${businessId}/expenses/${expense.id}`} className="font-medium underline">
              {expense.description}
            </Link>
            <span className="block text-muted-foreground">
              {note(expense)} · {expenseLabel(expense)}
            </span>
          </span>
          <span className="font-medium">{formatMoney(expense.amount)}</span>
          {action(expense)}
        </li>
      ))}
    </ul>
  )
}
