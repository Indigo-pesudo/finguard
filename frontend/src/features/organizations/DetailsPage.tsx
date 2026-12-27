import { useState } from 'react'
import { useStates, useUpdateBusiness, type Business } from '@/features/organizations/api'
import { BusinessForm } from '@/features/organizations/BusinessForm'
import { gstStatusLabels } from '@/features/organizations/labels'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'

export function DetailsPage() {
  const business = useCurrentBusiness()
  return (
    <>
      <h1 className="mb-6 text-2xl font-semibold">Business details</h1>
      {business.role === 'OWNER' ? <EditDetails business={business} /> : <ReadDetails business={business} />}
    </>
  )
}

function EditDetails({ business }: { business: Business }) {
  // What this form started from. If someone else saves meanwhile, the background refresh must not
  // replace it: the backend then reports the conflict instead of losing an edit.
  const [original, setOriginal] = useState(business)
  const update = useUpdateBusiness(business.id)
  return (
    <>
      <BusinessForm
        key={original.version}
        initial={original}
        submitLabel="Save changes"
        pending={update.isPending}
        error={update.error}
        onSubmit={(details) => update.mutate({ version: original.version, details }, { onSuccess: setOriginal })}
      />
      {update.isSuccess && (
        <p role="status" className="mt-4 text-sm">
          Saved.
        </p>
      )}
    </>
  )
}

function ReadDetails({ business }: { business: Business }) {
  const states = useStates()
  const rows = [
    ['Legal name', business.legalName],
    ['Address', business.address],
    ['State', states.data?.find((state) => state.code === business.stateCode)?.name ?? business.stateCode],
    ['GST status', gstStatusLabels[business.gstStatus]],
    ['GSTIN', business.gstin ?? 'None'],
    ['Invoice prefix', business.invoicePrefix],
    ['Round-off', business.roundOffEnabled ? 'On' : 'Off'],
  ]
  return (
    <>
      <dl className="grid max-w-lg grid-cols-[auto_1fr] gap-x-8 gap-y-3 text-sm">
        {rows.map(([label, value]) => (
          <div key={label} className="contents">
            <dt className="text-muted-foreground">{label}</dt>
            <dd className="break-words whitespace-pre-line">{value}</dd>
          </div>
        ))}
      </dl>
      <p className="mt-6 text-sm text-muted-foreground">Only an Owner can change these details.</p>
    </>
  )
}
