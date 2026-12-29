import { useState } from 'react'
import { Link } from 'react-router'
import { FormField, SelectField } from '@/components/FormField'
import { QueryStatus } from '@/components/QueryStatus'
import { SubmitForm } from '@/components/SubmitForm'
import { Button } from '@/components/ui/button'
import { useBudgets, useSetBudget, type CategoryBudget } from '@/features/expenses/api'
import { leftText } from '@/features/expenses/labels'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { formatMonth, monthsAround, todayInIndia } from '@/lib/dates'
import { formErrors } from '@/lib/formErrors'
import { formatMoney } from '@/lib/money'
import { cn } from '@/lib/utils'

export function BudgetsPage() {
  const business = useCurrentBusiness()
  const [today] = useState(todayInIndia)
  const [month, setMonth] = useState(`${today.slice(0, 7)}-01`)
  const [editing, setEditing] = useState<string | null>(null)
  const budgets = useBudgets(business.id, month)
  return (
    <>
      <Link to={`/businesses/${business.id}/expenses`} className="mb-4 inline-block text-sm underline">
        All expenses
      </Link>
      <h1 className="mb-2 text-2xl font-semibold">Budgets</h1>
      <p className="mb-6 max-w-2xl text-sm text-muted-foreground">
        A monthly limit for each category. Spending counts by expense date, whether paid or not, and includes GST. What
        is left does not carry over. An alert appears from 80% of a limit, and another one above it.
      </p>
      <div className="mb-6 max-w-48">
        <SelectField
          label="Month"
          value={month}
          onChange={(event) => {
            setMonth(event.target.value)
            setEditing(null)
          }}
        >
          {monthsAround(today).map((first) => (
            <option key={first} value={first}>
              {formatMonth(first)}
            </option>
          ))}
        </SelectField>
      </div>
      {!budgets.data ? (
        <QueryStatus error={budgets.error} onRetry={() => budgets.refetch()} />
      ) : (
        <>
          {budgets.data.over && (
            <p className="mb-3 text-sm text-muted-foreground">This month is over, so its limits can no longer change.</p>
          )}
          <ul className="divide-y rounded-lg border">
            {budgets.data.categories.map((category) => (
              <li key={category.categoryId} className="px-4 py-3 text-sm">
                <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2">
                  <div className="min-w-0 flex-1 basis-64 break-words">
                    <div className="font-medium">
                      {category.categoryName}
                      {category.archived && <span className="text-muted-foreground"> (archived)</span>}
                    </div>
                    <BudgetFigures category={category} />
                  </div>
                  {business.role === 'OWNER' && !budgets.data.over && editing !== category.categoryId && (
                    <Button
                      variant="outline"
                      aria-label={`${category.limit ? 'Change' : 'Set'} the limit of ${category.categoryName}`}
                      onClick={() => setEditing(category.categoryId)}
                    >
                      {category.limit ? 'Change' : 'Set a limit'}
                    </Button>
                  )}
                </div>
                {editing === category.categoryId && (
                  <EditBudget businessId={business.id} month={month} category={category} onDone={() => setEditing(null)} />
                )}
              </li>
            ))}
          </ul>
          {business.role !== 'OWNER' && (
            <p className="mt-6 text-sm text-muted-foreground">Only an Owner can change the limits.</p>
          )}
        </>
      )}
    </>
  )
}

function BudgetFigures({ category }: { category: CategoryBudget }) {
  const { limit, spent, left, percentage, level } = category
  if (limit === null || left === null) {
    return <p className="text-muted-foreground">{formatMoney(spent)} spent, no limit</p>
  }
  return (
    <>
      <p className={cn('text-muted-foreground', level === 'OVER' && 'font-medium text-destructive')}>
        {formatMoney(spent)} of {formatMoney(limit)} ({percentage}%) · {leftText(left)}
      </p>
      {/* Only a picture of the percentage above. */}
      <div aria-hidden className="mt-1.5 h-2 w-full max-w-sm overflow-hidden rounded-full bg-muted">
        <div
          className={cn('h-full bg-foreground', level === 'OVER' && 'bg-destructive')}
          style={{ width: `${Math.min(Number(percentage), 100)}%` }}
        />
      </div>
    </>
  )
}

type EditProps = { businessId: string; month: string; category: CategoryBudget; onDone: () => void }

function EditBudget({ businessId, month, category, onDone }: EditProps) {
  const save = useSetBudget(businessId)
  const { form, fields } = formErrors(save.error)
  return (
    <div className="mt-3 max-w-sm">
      <SubmitForm
        submitLabel="Save limit"
        pending={save.isPending}
        error={form ?? fields.month}
        onSubmit={(values) =>
          save.mutate(
            { categoryId: category.categoryId, request: { month, amount: values.amount?.trim() || null } },
            { onSuccess: onDone },
          )
        }
      >
        <FormField
          label={`Monthly limit for ${category.categoryName} in ₹`}
          name="amount"
          inputMode="decimal"
          defaultValue={category.limit ?? ''}
          hint={`From ${formatMonth(month)} on, also for later months. Leave it empty for no limit.`}
          error={fields.amount}
          autoFocus
        />
      </SubmitForm>
      <Button variant="outline" className="mt-2" onClick={onDone}>
        Cancel
      </Button>
    </div>
  )
}
