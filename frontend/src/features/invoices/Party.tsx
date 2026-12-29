import type { Invoice } from '@/features/invoices/api'
import { useStateName } from '@/features/organizations/useStateName'

/** The seller or the customer on a permanent document. */
export function Party({ label, party }: { label: string; party: NonNullable<Invoice['issued']>['seller'] }) {
  const state = useStateName()
  return (
    <section className="min-w-0 break-words">
      <h2 className="text-muted-foreground">{label}</h2>
      <p className="font-medium">{party.name}</p>
      {party.address && <p className="whitespace-pre-line">{party.address}</p>}
      <p>{state(party.stateCode)}</p>
      {party.gstin && <p>GSTIN {party.gstin}</p>}
    </section>
  )
}
