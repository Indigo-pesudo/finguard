import type { Invoice } from '@/features/invoices/api'
import { InvoiceAmounts } from '@/features/invoices/InvoiceAmounts'
import { useStates } from '@/features/organizations/api'
import { formatDate } from '@/lib/dates'

/** A draft as last saved. */
export function SavedInvoice({ invoice }: { invoice: Invoice }) {
  const states = useStates()
  const place = states.data?.find((state) => state.code === invoice.placeOfSupply)?.name ?? invoice.placeOfSupply
  return (
    <>
      <p className="mb-4 text-sm text-muted-foreground">
        {invoice.customerName} · {formatDate(invoice.invoiceDate)}, due {formatDate(invoice.dueDate)} · Place of supply:{' '}
        {place}
      </p>
      <InvoiceAmounts invoice={invoice} />
      <p className="mt-6 text-sm text-muted-foreground">
        FinGuard helps with GST calculations. It does not guarantee that an invoice meets legal requirements.
      </p>
    </>
  )
}
