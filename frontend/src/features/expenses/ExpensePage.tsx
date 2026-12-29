import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { TextAreaField } from '@/components/FormField'
import { QueryStatus } from '@/components/QueryStatus'
import { SubmitForm } from '@/components/SubmitForm'
import { Button } from '@/components/ui/button'
import {
  useCorrectExpense,
  useExpense,
  useLinkExpense,
  useMarkPaid,
  useRecurringExpenses,
  useUpdateExpense,
  type Correction,
  type Expense,
  type RecurringLink,
} from '@/features/expenses/api'
import { ExpenseForm } from '@/features/expenses/ExpenseForm'
import { expenseLabel } from '@/features/expenses/labels'
import { RecurringFields } from '@/features/expenses/RecurringFields'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { paidValues } from '@/features/payments/api'
import { methodLabels } from '@/features/payments/labels'
import { PaidFields } from '@/features/payments/PaidFields'
import { formatDate, formatMoment, formatMonth } from '@/lib/dates'
import { formErrors } from '@/lib/formErrors'
import { formatMoney } from '@/lib/money'
import { cn } from '@/lib/utils'

export function ExpensePage() {
  const business = useCurrentBusiness()
  const { expenseId = '' } = useParams()
  const expense = useExpense(business.id, expenseId)
  const [open, setOpen] = useState<'edit' | 'pay' | 'link' | Correction>()
  if (!expense.data) return <QueryStatus error={expense.error} onRetry={() => expense.refetch()} />
  const { status, voided } = expense.data
  const canLink = business.role !== 'VIEWER' && status !== 'VOID'
  const canEdit = canLink && status === 'UNPAID'
  const isOwner = business.role === 'OWNER'
  const props = { businessId: business.id, expense: expense.data, onDone: () => setOpen(undefined) }
  return (
    <>
      <Link to={`/businesses/${business.id}/expenses`} className="mb-4 inline-block text-sm underline">
        All expenses
      </Link>
      <h1 className="mb-4 text-2xl font-semibold break-words">{expense.data.description}</h1>
      {voided && (
        <p className="mb-4 rounded-lg border-2 border-destructive px-4 py-3 text-sm break-words text-destructive">
          <strong>Void</strong> since {formatMoment(voided.voidedAt)}. Reason: {voided.reason}
        </p>
      )}
      <Facts businessId={business.id} expense={expense.data} />
      {expense.data.payments.length > 0 && <PaymentHistory payments={expense.data.payments} />}
      {!open && (
        <div className="mt-8 flex flex-wrap gap-3">
          {canEdit && (
            <>
              <Button size="lg" onClick={() => setOpen('pay')}>
                Mark as paid
              </Button>
              <Button size="lg" variant="outline" onClick={() => setOpen('edit')}>
                Edit
              </Button>
            </>
          )}
          {canLink && (
            <Button size="lg" variant="outline" onClick={() => setOpen('link')}>
              Recurring expense
            </Button>
          )}
          {isOwner && status === 'UNPAID' && (
            <Button size="lg" variant="destructive" onClick={() => setOpen('void')}>
              Void this expense
            </Button>
          )}
          {isOwner && status === 'PAID' && (
            <Button size="lg" variant="destructive" onClick={() => setOpen('reopen')}>
              Reopen this expense
            </Button>
          )}
        </div>
      )}
      {open && (
        <section className="mt-8">
          {open === 'edit' && <EditExpense {...props} />}
          {open === 'pay' && <MarkPaid {...props} />}
          {open === 'link' && <LinkExpense {...props} />}
          {(open === 'reopen' || open === 'void') && <CorrectExpense {...props} action={open} />}
          <Button variant="ghost" className="mt-3" onClick={() => setOpen(undefined)}>
            Cancel
          </Button>
        </section>
      )}
    </>
  )
}

function Facts({ businessId, expense }: { businessId: string; expense: Expense }) {
  const facts = [
    ['Amount', formatMoney(expense.amount)],
    ['Status', expenseLabel(expense)],
    ['Category', expense.categoryName],
    ['Vendor', expense.vendorName ?? 'None'],
    ['Expense date', formatDate(expense.expenseDate)],
    ['Due', formatDate(expense.dueDate)],
  ]
  return (
    <dl className="mb-6 flex flex-wrap gap-x-10 gap-y-2 text-sm">
      {facts.map(([label, value]) => (
        <div key={label} className="min-w-0">
          <dt className="text-muted-foreground">{label}</dt>
          <dd className="font-medium break-words">{value}</dd>
        </div>
      ))}
      {expense.recurring && (
        <div className="min-w-0">
          <dt className="text-muted-foreground">Recurring expense</dt>
          <dd className="font-medium break-words">
            <Link
              to={`/businesses/${businessId}/expenses/recurring/${expense.recurring.recurringExpenseId}`}
              className="underline"
            >
              {expense.recurring.description}
            </Link>
            , {formatMonth(expense.recurring.period)}
          </dd>
        </div>
      )}
    </dl>
  )
}

function PaymentHistory({ payments }: { payments: Expense['payments'] }) {
  return (
    <>
      <h2 className="mb-2 text-lg font-semibold">Payments</h2>
      <ul className="divide-y rounded-lg border">
        {payments.map((payment, index) => (
          <li key={index} className="flex flex-wrap justify-between gap-x-4 px-4 py-3 text-sm">
            <span className="min-w-0 break-words text-muted-foreground">
              {[formatDate(payment.paidOn), methodLabels[payment.method], payment.reference].filter(Boolean).join(' · ')}
              {payment.reversal && (
                <span className="block text-destructive">
                  Reversed on {formatMoment(payment.reversal.reversedAt)}. Reason: {payment.reversal.reason}
                </span>
              )}
            </span>
            <span className={cn('font-medium', payment.reversal && 'line-through')}>{formatMoney(payment.amount)}</span>
          </li>
        ))}
      </ul>
    </>
  )
}

type ActionProps = { businessId: string; expense: Expense; onDone: () => void }

function EditExpense({ businessId, expense, onDone }: ActionProps) {
  // What this form started from: a background refresh must not replace it, so the backend can report a
  // conflict instead of losing an edit.
  const [original] = useState(expense)
  const update = useUpdateExpense(businessId, expense.id)
  return (
    <>
      <h2 className="mb-4 text-lg font-semibold">Edit this expense</h2>
      <ExpenseForm
        businessId={businessId}
        initial={original}
        submitLabel="Save changes"
        pending={update.isPending}
        error={update.error}
        onSubmit={(details) => update.mutate({ version: original.version, details }, { onSuccess: onDone })}
      />
    </>
  )
}

function LinkExpense({ businessId, expense, onDone }: ActionProps) {
  const [original] = useState(expense)
  const saved = original.recurring
    ? { recurringExpenseId: original.recurring.recurringExpenseId, period: original.recurring.period }
    : undefined
  const [recurring, setRecurring] = useState<RecurringLink | null>(saved ?? null)
  const schedules = useRecurringExpenses(businessId)
  const link = useLinkExpense(businessId)
  const { form, fields } = formErrors(link.error)
  return (
    <>
      <h2 className="mb-1 text-lg font-semibold">Recurring expense</h2>
      <p className="mb-4 text-sm text-muted-foreground">
        This only says what the expense belongs to. Its amount, dates and payments stay the same.
      </p>
      {schedules.data?.length === 0 ? (
        <p className="text-sm">
          There are none yet.{' '}
          <Link to={`/businesses/${businessId}/expenses/recurring/new`} className="underline">
            Add a recurring expense
          </Link>
        </p>
      ) : (
        <SubmitForm
          className="max-w-2xl"
          submitLabel="Save"
          pending={link.isPending}
          error={form}
          onSubmit={() =>
            link.mutate({ id: original.id, version: original.version, recurring }, { onSuccess: onDone })
          }
        >
          <RecurringFields
            businessId={businessId}
            saved={saved}
            value={recurring}
            errors={fields}
            onChange={setRecurring}
          />
        </SubmitForm>
      )}
    </>
  )
}

function MarkPaid({ businessId, expense, onDone }: ActionProps) {
  const markPaid = useMarkPaid(businessId, expense.id)
  const { form, fields } = formErrors(markPaid.error)
  return (
    <>
      <h2 className="mb-1 text-lg font-semibold">Mark as paid</h2>
      <p className="mb-4 text-sm text-muted-foreground">
        This records a payment of the full amount, {formatMoney(expense.amount)}.
      </p>
      <SubmitForm
        className="max-w-xl"
        submitLabel="Record payment"
        pending={markPaid.isPending}
        error={form}
        onSubmit={(values) =>
          markPaid.mutate({ version: expense.version, payment: paidValues(values) }, { onSuccess: onDone })
        }
      >
        <div className="grid gap-4 sm:grid-cols-2">
          <PaidFields errors={fields} prefix="payment." />
        </div>
      </SubmitForm>
    </>
  )
}

const corrections = {
  reopen: {
    title: 'Reopen this expense',
    explanation:
      'Use this if the payment was recorded by mistake or did not go through, not for a refund. The payment stays in the history, and the expense is unpaid again.',
    submit: 'Reopen expense',
  },
  void: {
    title: 'Void this expense',
    explanation: 'It stays in the list, marked as void, and no longer counts. This cannot be undone.',
    submit: 'Void expense',
  },
}

function CorrectExpense({ businessId, expense, onDone, action }: ActionProps & { action: Correction }) {
  const correct = useCorrectExpense(businessId, expense.id, action)
  const { form, fields } = formErrors(correct.error)
  const { title, explanation, submit } = corrections[action]
  return (
    <div className="max-w-md">
      <h2 className="mb-1 text-lg font-semibold">{title}</h2>
      <p className="mb-4 text-sm text-muted-foreground">{explanation}</p>
      <SubmitForm
        submitLabel={submit}
        pending={correct.isPending}
        error={form}
        onSubmit={(values) =>
          correct.mutate({ version: expense.version, reason: values.reason ?? '' }, { onSuccess: onDone })
        }
      >
        <TextAreaField label="Reason" name="reason" maxLength={500} error={fields.reason} />
      </SubmitForm>
    </div>
  )
}
