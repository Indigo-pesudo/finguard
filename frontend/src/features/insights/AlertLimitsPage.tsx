import { useState } from 'react'
import { Link } from 'react-router'
import { FormField } from '@/components/FormField'
import { QueryStatus } from '@/components/QueryStatus'
import { SubmitForm } from '@/components/SubmitForm'
import { useAlertLimits, useUpdateAlertLimits, type AlertLimits, type SavedLimits } from '@/features/insights/api'
import { limitGroups } from '@/features/insights/labels'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { formErrors } from '@/lib/formErrors'

export function AlertLimitsPage() {
  const business = useCurrentBusiness()
  const saved = useAlertLimits(business.id)
  return (
    <>
      <Link to=".." relative="path" className="text-sm underline">
        All alerts
      </Link>
      <h1 className="mt-2 mb-2 text-2xl font-semibold">Alert limits</h1>
      <p className="mb-6 max-w-2xl text-sm text-muted-foreground">
        Strict limits find more, and also raise more false alarms. Every overdue invoice raises an alert, so that rule
        has no limits. Budget alerts follow the limits on the Budgets page.
      </p>
      {!saved.data ? (
        <QueryStatus error={saved.error} onRetry={() => saved.refetch()} />
      ) : business.role === 'OWNER' ? (
        <EditLimits businessId={business.id} saved={saved.data} />
      ) : (
        <ReadLimits limits={saved.data.limits} />
      )}
    </>
  )
}

function EditLimits({ businessId, saved }: { businessId: string; saved: SavedLimits }) {
  // What this form started from, as on the details page: a background refresh must not replace it.
  const [original, setOriginal] = useState(saved)
  const update = useUpdateAlertLimits(businessId)
  const errors = formErrors(update.error)
  return (
    <>
      <SubmitForm
        key={original.version}
        className="max-w-lg space-y-8"
        submitLabel="Save limits"
        pending={update.isPending}
        error={errors.form}
        onSubmit={(values) => {
          const limits = Object.fromEntries(
            limitGroups.flatMap(({ fields }) => fields.map(([name]) => [name, values[name] ?? ''])),
          ) as AlertLimits
          update.mutate({ version: original.version, limits }, { onSuccess: setOriginal })
        }}
      >
        {limitGroups.map(({ title, note, fields }) => (
          <fieldset key={title} className="space-y-3">
            <legend className="font-semibold">{title}</legend>
            <p className="text-sm text-muted-foreground">{note}</p>
            {fields.map(([name, label]) => (
              <FormField
                key={name}
                label={label}
                name={name}
                inputMode="decimal"
                defaultValue={original.limits[name]}
                error={errors.fields[name]}
              />
            ))}
          </fieldset>
        ))}
      </SubmitForm>
      {update.isSuccess && (
        <p role="status" className="mt-4 text-sm">
          Saved. The alerts now follow these limits.
        </p>
      )}
    </>
  )
}

function ReadLimits({ limits }: { limits: AlertLimits }) {
  return (
    <>
      <dl className="grid max-w-lg grid-cols-[auto_1fr] gap-x-8 gap-y-3 text-sm">
        {limitGroups.flatMap(({ title, fields }) =>
          fields.map(([name, label]) => (
            <div key={name} className="contents">
              <dt className="text-muted-foreground">
                {title}: {label.toLowerCase()}
              </dt>
              <dd>{limits[name]}</dd>
            </div>
          )),
        )}
      </dl>
      <p className="mt-6 text-sm text-muted-foreground">Only an Owner can change these limits.</p>
    </>
  )
}
