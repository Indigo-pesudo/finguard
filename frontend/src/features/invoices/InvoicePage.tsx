import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { QueryStatus } from '@/components/QueryStatus'
import { Button } from '@/components/ui/button'
import { useDeleteInvoice, useInvoice, useIssueInvoice, useUpdateInvoice, type Invoice } from '@/features/invoices/api'
import { IssuedInvoice } from '@/features/invoices/IssuedInvoice'
import { InvoiceForm } from '@/features/invoices/InvoiceForm'
import { SavedInvoice } from '@/features/invoices/SavedInvoice'
import type { Business } from '@/features/organizations/api'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { useTaxRates } from '@/features/taxRates/api'
import { formErrors } from '@/lib/formErrors'
import { formatMoney } from '@/lib/money'

export function InvoicePage() {
  const business = useCurrentBusiness()
  const { invoiceId = '' } = useParams()
  const invoice = useInvoice(business.id, invoiceId)
  return (
    <>
      <Link to={`/businesses/${business.id}/invoices`} className="mb-4 inline-block text-sm underline print:hidden">
        All invoices
      </Link>
      {!invoice.data?.issued && <h1 className="mb-6 text-2xl font-semibold">Draft invoice</h1>}
      {!invoice.data ? (
        <QueryStatus error={invoice.error} onRetry={() => invoice.refetch()} />
      ) : invoice.data.issued ? (
        <IssuedInvoice business={business} invoice={invoice.data} issued={invoice.data.issued} />
      ) : business.role === 'VIEWER' ? (
        <SavedInvoice invoice={invoice.data} />
      ) : (
        <EditDraft key={invoiceId} business={business} invoice={invoice.data} />
      )}
    </>
  )
}

function EditDraft({ business, invoice }: { business: Business; invoice: Invoice }) {
  // What this form started from, as in the business details form: a background refresh must not
  // replace it, so the backend can report a conflict instead of losing an edit.
  const [original, setOriginal] = useState(invoice)
  const [saved, setSaved] = useState(false)
  const [dirty, setDirty] = useState(false)
  const taxRates = useTaxRates(business.id)
  const update = useUpdateInvoice(business.id, invoice.id)
  const remove = useDeleteInvoice(business.id, invoice.id)
  const navigate = useNavigate()
  return (
    <>
      <section aria-labelledby="saved" className="mb-10">
        <h2 id="saved" className="mb-2 text-lg font-semibold">
          Saved amounts
        </h2>
        <SavedInvoice invoice={original} />
        {saved && (
          <p role="status" className="mt-4 text-sm">
            Saved.
          </p>
        )}
        {/* The key removes an old error once the draft is saved. */}
        <IssueDraft key={original.version} businessId={business.id} invoice={original} dirty={dirty} />
      </section>
      <h2 className="mb-1 text-lg font-semibold">Edit</h2>
      <p className="mb-4 text-sm text-muted-foreground">The amounts above change when you save.</p>
      {!taxRates.data ? (
        <QueryStatus error={taxRates.error} onRetry={() => taxRates.refetch()} />
      ) : (
        <InvoiceForm
          key={original.version}
          business={business}
          taxRates={taxRates.data}
          initial={original}
          onDirtyChange={setDirty}
          onSave={async (details) => {
            setSaved(false)
            setOriginal(await update.mutateAsync({ version: original.version, details }))
            setSaved(true)
          }}
        />
      )}
      <div className="mt-10">
        {remove.error && (
          <p role="alert" className="mb-2 text-sm text-destructive">
            {remove.error.message}
          </p>
        )}
        <Button
          variant="destructive"
          disabled={remove.isPending}
          onClick={() => {
            if (!window.confirm('Delete this draft? This cannot be undone.')) return
            remove.mutate(original.version, {
              onSuccess: () => navigate(`/businesses/${business.id}/invoices`, { replace: true }),
            })
          }}
        >
          Delete draft
        </Button>
      </div>
    </>
  )
}

/** Issues the saved draft, so changes in the form must be saved first. */
function IssueDraft({ businessId, invoice, dirty }: { businessId: string; invoice: Invoice; dirty: boolean }) {
  const issue = useIssueInvoice(businessId, invoice.id)
  const errors = formErrors(issue.error)
  const messages = [errors.form, ...Object.values(errors.fields)].filter(Boolean)
  return (
    <div className="mt-6">
      {messages.length > 0 && (
        <p role="alert" className="mb-3 text-sm text-destructive">
          {messages.join(' ')}
        </p>
      )}
      <Button
        size="lg"
        disabled={dirty || issue.isPending}
        onClick={() => {
          const question = `Issue this invoice to ${invoice.customerName} for ${formatMoney(invoice.total)}?`
          if (window.confirm(`${question} It gets a number and can no longer be changed.`)) {
            issue.mutate({ version: invoice.version, total: invoice.total })
          }
        }}
      >
        Issue invoice
      </Button>
      {dirty && <p className="mt-2 text-sm text-muted-foreground">Save your changes before issuing.</p>}
    </div>
  )
}
