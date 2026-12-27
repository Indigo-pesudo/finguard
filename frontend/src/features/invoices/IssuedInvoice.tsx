import { useState } from 'react'
import { TextAreaField } from '@/components/FormField'
import { SubmitForm } from '@/components/SubmitForm'
import { Button } from '@/components/ui/button'
import { useVoidInvoice, type Invoice } from '@/features/invoices/api'
import { InvoiceAmounts } from '@/features/invoices/InvoiceAmounts'
import { InvoicePayments } from '@/features/invoices/InvoicePayments'
import { documentTitles } from '@/features/invoices/labels'
import { useStates, type Business } from '@/features/organizations/api'
import { formatDate, formatMoment } from '@/lib/dates'
import { formErrors } from '@/lib/formErrors'

type Issued = NonNullable<Invoice['issued']>

/** The permanent document. Everything comes from the copies made when it was issued. */
export function IssuedInvoice({ business, invoice, issued }: { business: Business; invoice: Invoice; issued: Issued }) {
  const states = useStates()
  const state = (code: string) => `${states.data?.find((item) => item.code === code)?.name ?? 'State'} (${code})`
  const hasTaxableItems = ['TAX_INVOICE', 'INVOICE_CUM_BILL_OF_SUPPLY'].includes(issued.documentType)
  const facts = [
    ['Number', issued.invoiceNumber],
    ['Date', formatDate(invoice.invoiceDate)],
    ['Due', formatDate(invoice.dueDate)],
    ['Place of supply', state(invoice.placeOfSupply)],
  ]
  return (
    <>
      <div className="mb-6 print:hidden">
        <Button variant="outline" onClick={() => window.print()}>
          Print or save as PDF
        </Button>
      </div>
      <article aria-label={issued.invoiceNumber}>
        {invoice.voided && (
          <p className="mb-4 rounded-lg border-2 border-destructive px-4 py-3 text-sm break-words text-destructive">
            <strong className="text-base">VOID</strong> since {formatMoment(invoice.voided.voidedAt)}. Reason:{' '}
            {invoice.voided.reason}
          </p>
        )}
        {issued.sellerGstStatus === 'COMPOSITION' && (
          // Exact words from rule 5(1)(f) of the CGST Rules.
          <p className="mb-2 text-sm">composition taxable person, not eligible to collect tax on supplies</p>
        )}
        <h1 className="mb-4 text-2xl font-semibold">{documentTitles[issued.documentType]}</h1>
        <dl className="mb-6 flex flex-wrap gap-x-10 gap-y-2 text-sm">
          {facts.map(([label, value]) => (
            <div key={label}>
              <dt className="text-muted-foreground">{label}</dt>
              <dd className="font-medium">{value}</dd>
            </div>
          ))}
        </dl>
        <div className="mb-6 grid grid-cols-2 gap-6 text-sm">
          <Party label="From" party={issued.seller} state={state} />
          <Party label="To" party={issued.customer} state={state} />
        </div>
        <InvoiceAmounts invoice={invoice} />
        <div className="mt-8 flex justify-between gap-6 text-sm">
          <p>{hasTaxableItems && 'Tax payable on reverse charge: No'}</p>
          <div className="text-right">
            <p className="break-words">For {issued.seller.name}</p>
            <p className="mt-12 border-t pt-1 text-muted-foreground">Authorised signature</p>
          </div>
        </div>
      </article>
      <p className="mt-8 text-sm text-muted-foreground print:hidden">
        FinGuard does not guarantee that this document meets GST requirements. Ask an accountant before relying on it.
      </p>
      <InvoicePayments business={business} invoice={invoice} />
      {business.role === 'OWNER' && invoice.balance && (
        <VoidInvoice businessId={business.id} invoice={invoice} number={issued.invoiceNumber} />
      )}
    </>
  )
}

function Party({ label, party, state }: { label: string; party: Issued['seller']; state: (code: string) => string }) {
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

function VoidInvoice({ businessId, invoice, number }: { businessId: string; invoice: Invoice; number: string }) {
  const voidInvoice = useVoidInvoice(businessId, invoice.id)
  const [open, setOpen] = useState(false)
  const errors = formErrors(voidInvoice.error)
  return (
    <section className="mt-10 max-w-md print:hidden">
      {!open ? (
        <Button variant="destructive" onClick={() => setOpen(true)}>
          Void this invoice
        </Button>
      ) : (
        <>
          <h2 className="mb-1 text-lg font-semibold">Void this invoice</h2>
          <p className="mb-4 text-sm text-muted-foreground">
            It stays in the list with its number, marked as void. This cannot be undone. If it has payments, reverse them
            first.
          </p>
          <SubmitForm
            submitLabel={`Void ${number}`}
            pending={voidInvoice.isPending}
            error={errors.form}
            onSubmit={(values) => voidInvoice.mutate({ version: invoice.version, reason: values.reason ?? '' })}
          >
            <TextAreaField label="Reason" name="reason" maxLength={500} error={errors.fields.reason} />
          </SubmitForm>
        </>
      )}
    </section>
  )
}
