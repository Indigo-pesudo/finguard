import { useState } from 'react'
import { FormField, SelectField } from '@/components/FormField'
import { QueryStatus } from '@/components/QueryStatus'
import { SubmitForm } from '@/components/SubmitForm'
import { ContactField } from '@/features/contacts/ContactField'
import { useCategories, type Expense, type ExpenseDetails, type RecurringLink } from '@/features/expenses/api'
import { RecurringFields } from '@/features/expenses/RecurringFields'
import { paidValues } from '@/features/payments/api'
import { PaidFields } from '@/features/payments/PaidFields'
import { todayInIndia } from '@/lib/dates'
import { formErrors } from '@/lib/formErrors'

type Props = {
  businessId: string
  /** The saved expense when editing. Only a new expense can be marked as already paid here. */
  initial?: Expense
  submitLabel: string
  pending: boolean
  error: Error | null
  onSubmit: (details: ExpenseDetails) => void
}

export function ExpenseForm({ businessId, initial, submitLabel, pending, error, onSubmit }: Props) {
  const categories = useCategories(businessId)
  const [vendorId, setVendorId] = useState(initial?.vendorId ?? '')
  const [paid, setPaid] = useState(false)
  // Only for a new expense, like the payment. A saved one has its own form for this.
  const [recurring, setRecurring] = useState<RecurringLink | null>(null)
  const { form, fields } = formErrors(error)
  if (!categories.data) return <QueryStatus error={categories.error} onRetry={() => categories.refetch()} />
  // An archived category stays available for the expense that already has it.
  const options = categories.data.filter((category) => !category.archived || category.id === initial?.categoryId)
  return (
    <SubmitForm
      className="max-w-2xl"
      submitLabel={submitLabel}
      pending={pending}
      error={form}
      onSubmit={(values) =>
        onSubmit({
          categoryId: values.categoryId ?? '',
          vendorId: vendorId || null,
          description: values.description ?? '',
          amount: values.amount ?? '',
          expenseDate: values.expenseDate ?? '',
          dueDate: values.dueDate || null,
          payment: paid ? paidValues(values) : null,
          recurring,
        })
      }
    >
      <FormField
        label="What was it for?"
        name="description"
        maxLength={200}
        defaultValue={initial?.description}
        error={fields.description}
      />
      <div className="grid gap-4 sm:grid-cols-2">
        <SelectField
          label="Category"
          name="categoryId"
          defaultValue={initial?.categoryId ?? ''}
          error={fields.categoryId}
        >
          <option value="" disabled>
            Choose a category
          </option>
          {options.map((category) => (
            <option key={category.id} value={category.id}>
              {category.name}
            </option>
          ))}
        </SelectField>
        <FormField
          label="Amount in ₹"
          name="amount"
          inputMode="decimal"
          defaultValue={initial?.amount}
          hint="The whole amount, including GST. FinGuard does not calculate input tax credit."
          error={fields.amount}
        />
      </div>
      <ContactField
        businessId={businessId}
        type="VENDOR"
        optional
        value={vendorId}
        saved={initial?.vendorId && initial.vendorName ? { id: initial.vendorId, name: initial.vendorName } : undefined}
        error={fields.vendorId}
        onChange={setVendorId}
      />
      <div className="grid gap-4 sm:grid-cols-2">
        <FormField
          label="Expense date"
          name="expenseDate"
          type="date"
          defaultValue={initial?.expenseDate ?? todayInIndia()}
          hint="The date on the bill."
          error={fields.expenseDate}
        />
        {!paid && (
          <FormField
            label="Due date (optional)"
            name="dueDate"
            type="date"
            defaultValue={initial?.dueDate}
            hint="Empty means the same as the expense date."
            error={fields.dueDate}
          />
        )}
      </div>
      {!initial && <RecurringFields businessId={businessId} value={recurring} errors={fields} onChange={setRecurring} />}
      {!initial && (
        <label className="flex items-center gap-2 text-sm font-medium">
          <input type="checkbox" checked={paid} onChange={(event) => setPaid(event.target.checked)} />
          Already paid
        </label>
      )}
      {paid && (
        <div className="grid gap-4 sm:grid-cols-2">
          <PaidFields errors={fields} prefix="payment." />
        </div>
      )}
    </SubmitForm>
  )
}
