import { useState } from 'react'
import { FormField, SelectField } from '@/components/FormField'
import { QueryStatus } from '@/components/QueryStatus'
import { SubmitForm } from '@/components/SubmitForm'
import { Button } from '@/components/ui/button'
import { treatmentLabels } from '@/features/organizations/labels'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { useCreateTaxRate, useRetireTaxRate, useTaxRates, type TaxRate, type TaxTreatment } from '@/features/taxRates/api'
import { formatDate } from '@/lib/dates'
import { formErrors } from '@/lib/formErrors'

export function TaxRatesPage() {
  const business = useCurrentBusiness()
  const rates = useTaxRates(business.id)
  const retire = useRetireTaxRate(business.id)
  const isOwner = business.role === 'OWNER'
  return (
    <>
      <h1 className="mb-2 text-2xl font-semibold">Tax rates</h1>
      <p className="mb-6 max-w-2xl text-sm text-muted-foreground">
        {business.gstStatus === 'REGULAR'
          ? 'Within a state, half of the rate is charged as CGST and half as SGST or UTGST. Between states, all of it is IGST.'
          : 'This business cannot charge GST, so its invoices do not use tax rates.'}
      </p>
      {retire.error && (
        <p role="alert" className="mb-4 text-sm text-destructive">
          {retire.error.message}
        </p>
      )}
      {!rates.data ? (
        <QueryStatus error={rates.error} onRetry={() => rates.refetch()} />
      ) : rates.data.length === 0 ? (
        <p className="text-sm text-muted-foreground">No tax rates yet.</p>
      ) : (
        <ul className="divide-y rounded-lg border">
          {rates.data.map((rate) => (
            <li key={rate.id} className="flex flex-wrap items-center gap-3 px-4 py-3 text-sm">
              <div className="min-w-0 flex-1">
                <div className="font-medium break-words">{rate.name}</div>
                <div className="text-muted-foreground">{describe(rate)}</div>
              </div>
              {rate.retired ? (
                <span className="text-muted-foreground">Retired</span>
              ) : (
                isOwner && (
                  <Button
                    variant="outline"
                    aria-label={`Retire ${rate.name}`}
                    disabled={retire.isPending}
                    onClick={() => {
                      if (window.confirm(`Retire ${rate.name}? New invoices can no longer use it.`)) {
                        retire.mutate(rate.id)
                      }
                    }}
                  >
                    Retire
                  </Button>
                )
              )}
            </li>
          ))}
        </ul>
      )}
      {isOwner && <AddTaxRate businessId={business.id} />}
    </>
  )
}

function describe({ treatment, percentage, effectiveFrom, effectiveTo }: TaxRate) {
  const type = percentage ? `${percentage}%` : treatmentLabels[treatment]
  const from = formatDate(effectiveFrom)
  return effectiveTo ? `${type}, ${from} to ${formatDate(effectiveTo)}` : `${type}, from ${from}`
}

function AddTaxRate({ businessId }: { businessId: string }) {
  const create = useCreateTaxRate(businessId)
  const [treatment, setTreatment] = useState<TaxTreatment>('TAXABLE')
  const errors = formErrors(create.error)
  return (
    <section className="mt-10 max-w-sm">
      <h2 className="mb-1 text-lg font-semibold">Add a tax rate</h2>
      <p className="mb-4 text-sm text-muted-foreground">
        A rate cannot be edited. To change one, retire it and add another.
      </p>
      <SubmitForm
        submitLabel="Add tax rate"
        pending={create.isPending}
        error={errors.form}
        onSubmit={(values, form) =>
          create.mutate(
            {
              name: values.name ?? '',
              treatment,
              percentage: treatment === 'TAXABLE' ? values.percentage || null : null,
              effectiveFrom: values.effectiveFrom ?? '',
              effectiveTo: values.effectiveTo || null,
            },
            {
              onSuccess: () => {
                form.reset()
                setTreatment('TAXABLE')
              },
            },
          )
        }
      >
        <FormField label="Name" name="name" hint='Shown on invoices, such as "GST 18%".' error={errors.fields.name} />
        <SelectField
          label="Type"
          name="treatment"
          value={treatment}
          onChange={(event) => setTreatment(event.target.value as TaxTreatment)}
          error={errors.fields.treatment}
        >
          {Object.entries(treatmentLabels).map(([value, label]) => (
            <option key={value} value={value}>
              {label}
            </option>
          ))}
        </SelectField>
        {treatment === 'TAXABLE' && (
          <FormField
            label="GST percentage"
            name="percentage"
            inputMode="decimal"
            hint="The whole rate, such as 18."
            error={errors.fields.percentage}
          />
        )}
        <FormField label="First day" name="effectiveFrom" type="date" error={errors.fields.effectiveFrom} />
        <FormField label="Last day (optional)" name="effectiveTo" type="date" error={errors.fields.effectiveTo} />
      </SubmitForm>
    </section>
  )
}
