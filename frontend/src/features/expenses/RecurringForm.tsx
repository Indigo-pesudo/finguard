import { useState } from 'react'
import { FormField, SelectField } from '@/components/FormField'
import { QueryStatus } from '@/components/QueryStatus'
import { SubmitForm } from '@/components/SubmitForm'
import { ContactField } from '@/features/contacts/ContactField'
import { useCategories, type RecurringDetails, type RecurringExpense } from '@/features/expenses/api'
import { frequencyLabels } from '@/features/expenses/labels'
import { formErrors } from '@/lib/formErrors'

type Props = {
  businessId: string
  /** The saved one when editing. */
  initial?: RecurringExpense
  submitLabel: string
  pending: boolean
  error: Error | null
  onSubmit: (details: RecurringDetails) => void
}

export function RecurringForm({ businessId, initial, submitLabel, pending, error, onSubmit }: Props) {
  const categories = useCategories(businessId)
  const [vendorId, setVendorId] = useState(initial?.vendorId ?? '')
  const { form, fields } = formErrors(error)
  if (!categories.data) return <QueryStatus error={categories.error} onRetry={() => categories.refetch()} />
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
          frequency: values.frequency as RecurringDetails['frequency'],
          firstDueOn: values.firstDueOn ?? '',
          endsOn: values.endsOn || null,
        })
      }
    >
      <FormField
        label="What is it for?"
        name="description"
        maxLength={200}
        defaultValue={initial?.description}
        hint="Such as “Shop rent”."
        error={fields.description}
      />
      <div className="grid gap-4 sm:grid-cols-2">
        <SelectField label="Category" name="categoryId" defaultValue={initial?.categoryId ?? ''} error={fields.categoryId}>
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
          label="Expected amount in ₹"
          name="amount"
          inputMode="decimal"
          defaultValue={initial?.amount}
          hint="Including GST. The real bills can differ."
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
      <div className="grid gap-4 sm:grid-cols-3">
        <SelectField
          label="How often?"
          name="frequency"
          defaultValue={initial?.frequency ?? 'MONTHLY'}
          error={fields.frequency}
        >
          {Object.entries(frequencyLabels).map(([value, label]) => (
            <option key={value} value={value}>
              {label}
            </option>
          ))}
        </SelectField>
        <FormField
          label={initial ? 'First due date' : 'Next due date'}
          name="firstDueOn"
          type="date"
          defaultValue={initial?.firstDueOn}
          hint="The others are counted from it. The 31st becomes the last day of a shorter month."
          error={fields.firstDueOn}
        />
        <FormField
          label="Last day (optional)"
          name="endsOn"
          type="date"
          defaultValue={initial?.endsOn ?? undefined}
          hint="Nothing is due after it. Empty means it continues."
          error={fields.endsOn}
        />
      </div>
    </SubmitForm>
  )
}
