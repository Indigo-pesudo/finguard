import { useState } from 'react'
import { FormField, SelectField, TextAreaField } from '@/components/FormField'
import { SubmitForm } from '@/components/SubmitForm'
import { useStates, type BusinessDetails, type GstStatus } from '@/features/organizations/api'
import { gstStatusLabels } from '@/features/organizations/labels'
import { formErrors } from '@/lib/formErrors'

type Props = {
  initial?: BusinessDetails
  submitLabel: string
  pending: boolean
  error: Error | null
  onSubmit: (details: BusinessDetails) => void
}

/** Used to create a business and to edit one. */
export function BusinessForm({ initial, submitLabel, pending, error, onSubmit }: Props) {
  const states = useStates()
  const [gstStatus, setGstStatus] = useState<GstStatus>(initial?.gstStatus ?? 'UNREGISTERED')
  const errors = formErrors(error ?? states.error)
  return (
    <SubmitForm
      className="max-w-lg"
      submitLabel={submitLabel}
      pending={pending}
      error={errors.form}
      onSubmit={(values) =>
        onSubmit({
          legalName: values.legalName ?? '',
          address: values.address ?? '',
          stateCode: values.stateCode ?? '',
          gstStatus,
          gstin: gstStatus === 'UNREGISTERED' ? null : (values.gstin ?? ''),
          invoicePrefix: values.invoicePrefix ?? '',
          roundOffEnabled: values.roundOffEnabled === 'on',
        })
      }
    >
      <FormField
        label="Legal name"
        name="legalName"
        autoComplete="organization"
        defaultValue={initial?.legalName}
        error={errors.fields.legalName}
      />
      <TextAreaField label="Address" name="address" defaultValue={initial?.address} error={errors.fields.address} />
      <SelectField
        // The options arrive later. A new key makes the saved state selected once they do.
        key={states.data ? 'loaded' : 'loading'}
        label="State"
        name="stateCode"
        defaultValue={initial?.stateCode ?? ''}
        error={errors.fields.stateCode}
      >
        <option value="" disabled>
          {states.data ? 'Choose a state' : 'Loading…'}
        </option>
        {states.data?.map((state) => (
          <option key={state.code} value={state.code}>
            {state.name}
          </option>
        ))}
      </SelectField>
      <SelectField
        label="GST status"
        name="gstStatus"
        value={gstStatus}
        onChange={(event) => setGstStatus(event.target.value as GstStatus)}
        error={errors.fields.gstStatus}
      >
        {Object.entries(gstStatusLabels).map(([value, label]) => (
          <option key={value} value={value}>
            {label}
          </option>
        ))}
      </SelectField>
      {gstStatus !== 'UNREGISTERED' && (
        <FormField
          label="GSTIN"
          name="gstin"
          maxLength={20}
          defaultValue={initial?.gstin ?? ''}
          hint="We check the format, not whether the number is active."
          error={errors.fields.gstin}
        />
      )}
      <FormField
        label="Invoice prefix"
        name="invoicePrefix"
        maxLength={4}
        defaultValue={initial?.invoicePrefix ?? 'INV'}
        hint="Starts every invoice number, such as INV/26-27/0001."
        error={errors.fields.invoicePrefix}
      />
      <label className="flex items-center gap-2 text-sm">
        <input type="checkbox" name="roundOffEnabled" defaultChecked={initial?.roundOffEnabled} />
        Round invoice totals to the nearest rupee
      </label>
    </SubmitForm>
  )
}
