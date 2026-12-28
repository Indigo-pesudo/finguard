import { zodResolver } from '@hookform/resolvers/zod'
import { useEffect } from 'react'
import { useForm, useFieldArray, useWatch, type FieldPath } from 'react-hook-form'
import { FormField, SelectField } from '@/components/FormField'
import { Button } from '@/components/ui/button'
import { ContactField } from '@/features/contacts/ContactField'
import type { Invoice, InvoiceDetails } from '@/features/invoices/api'
import { emptyLine, invoiceSchema, toDetails, toValues, type InvoiceValues } from '@/features/invoices/formValues'
import type { Business } from '@/features/organizations/api'
import { StateField } from '@/features/organizations/StateField'
import type { TaxRate } from '@/features/taxRates/api'
import { formErrors } from '@/lib/formErrors'

type Props = {
  business: Business
  taxRates: TaxRate[]
  initial?: Invoice
  /** Rejects when the backend refuses the invoice. */
  onSave: (details: InvoiceDetails) => Promise<unknown>
  /** Told whether there are changes that are not saved yet. */
  onDirtyChange?: (dirty: boolean) => void
}

/** Used to create a draft and to edit one. */
export function InvoiceForm({ business, taxRates, initial, onSave, onDirtyChange }: Props) {
  const chargesGst = business.gstStatus === 'REGULAR'
  const { register, control, handleSubmit, setValue, setError, formState } = useForm<InvoiceValues>({
    resolver: zodResolver(invoiceSchema(chargesGst)),
    defaultValues: toValues(initial),
  })
  const lines = useFieldArray({ control, name: 'lines' })
  const [customerId, placeOfSupply, values] = useWatch({ control, name: ['customerId', 'placeOfSupply', 'lines'] })
  const { errors, isSubmitting, isDirty } = formState
  useEffect(() => onDirtyChange?.(isDirty), [isDirty, onDirtyChange])
  const formError = errors.root?.message ?? errors.root?.lines?.message

  // Unlike a registered field, setValue has to be told.
  const changed = { shouldDirty: true, shouldValidate: formState.isSubmitted }

  async function save(form: InvoiceValues) {
    try {
      await onSave(toDetails(form))
    } catch (error) {
      const problems = formErrors(error as Error)
      if (problems.form) setError('root', { message: problems.form })
      for (const [name, message] of Object.entries(problems.fields)) {
        // The backend writes "lines[0].quantity", and the form "lines.0.quantity".
        const field = name.replace(/\[(\d+)\]/g, '.$1') as FieldPath<InvoiceValues>
        setError(name === 'lines' ? 'root.lines' : field, { message }, { shouldFocus: true })
      }
    }
  }

  return (
    <form noValidate className="space-y-6" onSubmit={handleSubmit(save)}>
      {formError && (
        <p role="alert" className="rounded-lg bg-destructive/10 px-3 py-2 text-sm text-destructive">
          {formError}
        </p>
      )}
      <ContactField
        type="CUSTOMER"
        businessId={business.id}
        value={customerId}
        saved={initial && { id: initial.customerId, name: initial.customerName }}
        error={errors.customerId?.message}
        onChange={(id, contact) => {
          setValue('customerId', id, changed)
          // Usually right, but the user can change it.
          if (contact) setValue('placeOfSupply', contact.stateCode, changed)
        }}
      />
      <div className="grid gap-4 sm:grid-cols-3">
        <FormField
          label="Invoice date"
          type="date"
          {...register('invoiceDate')}
          error={errors.invoiceDate?.message}
        />
        <FormField label="Due date" type="date" {...register('dueDate')} error={errors.dueDate?.message} />
        <StateField
          label="Place of supply"
          name="placeOfSupply"
          value={placeOfSupply}
          onChange={(event) => setValue('placeOfSupply', event.target.value, changed)}
          error={errors.placeOfSupply?.message}
        />
      </div>
      {lines.fields.map((line, index) => {
        const problems = errors.lines?.[index]
        const savedRateId = initial?.lines.find((item) => item.taxRateId === values[index]?.taxRateId)?.taxRateId
        return (
          <fieldset key={line.id} className="space-y-4 rounded-lg border p-4">
            <legend className="px-1 text-sm font-medium">Line {index + 1}</legend>
            <div className="grid gap-4 sm:grid-cols-[1fr_10rem]">
              <FormField
                label="Description"
                {...register(`lines.${index}.description`)}
                error={problems?.description?.message}
              />
              <FormField
                label="HSN/SAC (optional)"
                inputMode="numeric"
                {...register(`lines.${index}.hsnSac`)}
                error={problems?.hsnSac?.message}
              />
            </div>
            <div className="grid gap-4 sm:grid-cols-3">
              <FormField
                label="Quantity"
                inputMode="decimal"
                {...register(`lines.${index}.quantity`)}
                error={problems?.quantity?.message}
              />
              <FormField
                label="Unit (optional)"
                placeholder="kg, box, hour"
                {...register(`lines.${index}.unit`)}
                error={problems?.unit?.message}
              />
              <FormField
                label={chargesGst ? 'Unit price in ₹, without GST' : 'Unit price in ₹'}
                inputMode="decimal"
                {...register(`lines.${index}.unitPrice`)}
                error={problems?.unitPrice?.message}
              />
            </div>
            <div className="grid gap-4 sm:grid-cols-3">
              <SelectField
                label="Discount type"
                {...register(`lines.${index}.discountType`)}
                error={problems?.discountType?.message}
              >
                <option value="">No discount</option>
                <option value="PERCENTAGE">Percent</option>
                <option value="AMOUNT">Rupees</option>
              </SelectField>
              {values[index]?.discountType && (
                <FormField
                  label={values[index].discountType === 'PERCENTAGE' ? 'Discount in %' : 'Discount in ₹'}
                  inputMode="decimal"
                  {...register(`lines.${index}.discountValue`)}
                  error={problems?.discountValue?.message}
                />
              )}
              {chargesGst && (
                <SelectField
                  label="Tax rate"
                  {...register(`lines.${index}.taxRateId`)}
                  error={problems?.taxRateId?.message}
                >
                  <option value="">Choose a tax rate</option>
                  {taxRates
                    .filter((rate) => !rate.retired || rate.id === savedRateId)
                    .map((rate) => (
                      <option key={rate.id} value={rate.id}>
                        {rate.retired ? `${rate.name} (retired)` : rate.name}
                      </option>
                    ))}
                </SelectField>
              )}
            </div>
            {lines.fields.length > 1 && (
              <Button variant="outline" aria-label={`Remove line ${index + 1}`} onClick={() => lines.remove(index)}>
                Remove line
              </Button>
            )}
          </fieldset>
        )
      })}
      <div className="flex flex-wrap gap-3">
        <Button variant="outline" size="lg" onClick={() => lines.append(emptyLine)}>
          Add a line
        </Button>
        <Button type="submit" size="lg" disabled={isSubmitting}>
          {isSubmitting ? 'Please wait…' : 'Save draft'}
        </Button>
      </div>
    </form>
  )
}
