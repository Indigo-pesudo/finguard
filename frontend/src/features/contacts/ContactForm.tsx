import { FormField, TextAreaField } from '@/components/FormField'
import { SubmitForm } from '@/components/SubmitForm'
import type { ContactDetails } from '@/features/contacts/api'
import { StateField } from '@/features/organizations/StateField'
import { formErrors } from '@/lib/formErrors'

type Props = {
  initial?: ContactDetails
  submitLabel: string
  pending: boolean
  error: Error | null
  onSubmit: (details: ContactDetails) => void
}

/** Used to add a contact and to edit one. */
export function ContactForm({ initial, submitLabel, pending, error, onSubmit }: Props) {
  const errors = formErrors(error)
  return (
    <SubmitForm
      className="max-w-lg"
      submitLabel={submitLabel}
      pending={pending}
      error={errors.form}
      onSubmit={(values) =>
        onSubmit({
          name: values.name ?? '',
          customer: values.customer === 'on',
          vendor: values.vendor === 'on',
          stateCode: values.stateCode ?? '',
          gstin: values.gstin || null,
          address: values.address || null,
        })
      }
    >
      <FormField label="Name" name="name" defaultValue={initial?.name} error={errors.fields.name} />
      <fieldset aria-describedby={errors.fields.customer ? 'contact-type-error' : undefined}>
        <legend className="mb-1.5 text-sm font-medium">This contact is a</legend>
        <div className="flex gap-6 text-sm">
          <label className="flex items-center gap-2">
            <input type="checkbox" name="customer" defaultChecked={initial?.customer ?? true} />
            Customer
          </label>
          <label className="flex items-center gap-2">
            <input type="checkbox" name="vendor" defaultChecked={initial?.vendor} />
            Vendor
          </label>
        </div>
        {errors.fields.customer && (
          <p id="contact-type-error" className="mt-1.5 text-sm text-destructive">
            {errors.fields.customer}
          </p>
        )}
      </fieldset>
      <StateField defaultValue={initial?.stateCode} error={errors.fields.stateCode} />
      <FormField
        label="GSTIN (optional)"
        name="gstin"
        maxLength={20}
        defaultValue={initial?.gstin ?? ''}
        hint="We check the format, not whether the number is active."
        error={errors.fields.gstin}
      />
      <TextAreaField
        label="Address (optional)"
        name="address"
        defaultValue={initial?.address ?? ''}
        error={errors.fields.address}
      />
    </SubmitForm>
  )
}
