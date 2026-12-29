import { SelectField } from '@/components/FormField'
import { useRecurringExpenses, type RecurringLink } from '@/features/expenses/api'
import { formatMonth, monthsAround, todayInIndia } from '@/lib/dates'

type Props = {
  businessId: string
  /** What the expense belongs to now. */
  saved?: RecurringLink
  value: RecurringLink | null
  errors: Record<string, string>
  onChange: (value: RecurringLink | null) => void
}

/** Chooses the recurring expense that an expense is the bill of, and the month it is for. */
export function RecurringFields({ businessId, saved, value, errors, onChange }: Props) {
  const recurring = useRecurringExpenses(businessId)
  // Without any there is nothing to choose, and most expenses do not need this.
  if (recurring.data?.length === 0) return null
  const months = [...new Set([...(saved?.period ? [saved.period] : []), ...monthsAround(todayInIndia())])].sort().reverse()
  return (
    <div className="grid gap-4 sm:grid-cols-2">
      <SelectField
        label="Recurring expense (optional)"
        value={value?.recurringExpenseId ?? ''}
        hint="Choose one if this is its bill, so it is not counted twice."
        error={errors['recurring.recurringExpenseId'] ?? recurring.error?.message}
        onChange={(event) =>
          onChange(event.target.value ? { recurringExpenseId: event.target.value, period: value?.period ?? null } : null)
        }
      >
        <option value="">None</option>
        {recurring.data?.map(({ id, description }) => (
          <option key={id} value={id}>
            {description}
          </option>
        ))}
      </SelectField>
      {value && (
        <SelectField
          label="For which month?"
          value={value.period ?? ''}
          error={errors['recurring.period']}
          onChange={(event) => onChange({ ...value, period: event.target.value || null })}
        >
          <option value="">The month it is due</option>
          {months.map((month) => (
            <option key={month} value={month}>
              {formatMonth(month)}
            </option>
          ))}
        </SelectField>
      )}
    </div>
  )
}
