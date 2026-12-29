import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { TextAreaField } from '@/components/FormField'
import { QueryStatus } from '@/components/QueryStatus'
import { SubmitForm } from '@/components/SubmitForm'
import { Button } from '@/components/ui/button'
import { useCreditNote, useVoidCredit, type CreditNote } from '@/features/creditNotes/api'
import { CreditAmounts } from '@/features/creditNotes/CreditAmounts'
import { Party } from '@/features/invoices/Party'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { formatDate, formatMoment } from '@/lib/dates'
import { formErrors } from '@/lib/formErrors'

/** The permanent document. Everything comes from the copies made when it was issued. */
export function CreditNotePage() {
  const business = useCurrentBusiness()
  const { creditNoteId = '' } = useParams()
  const creditNote = useCreditNote(business.id, creditNoteId)
  if (!creditNote.data) return <QueryStatus error={creditNote.error} onRetry={() => creditNote.refetch()} />
  const note = creditNote.data
  const facts = [
    ['Number', note.creditNoteNumber],
    ['Date', formatDate(note.creditDate)],
    ['For invoice', `${note.invoiceNumber} of ${formatDate(note.invoiceDate)}`],
    ['Reason', note.reason],
  ]
  return (
    <>
      <Link
        to={`/businesses/${business.id}/invoices/${note.invoiceId}`}
        className="mb-4 inline-block text-sm underline print:hidden"
      >
        Invoice {note.invoiceNumber}
      </Link>
      <div className="mb-6 print:hidden">
        <Button variant="outline" onClick={() => window.print()}>
          Print or save as PDF
        </Button>
      </div>
      <article aria-label={note.creditNoteNumber}>
        {note.voided && (
          <p className="mb-4 rounded-lg border-2 border-destructive px-4 py-3 text-sm break-words text-destructive">
            <strong className="text-base">VOID</strong> since {formatMoment(note.voided.voidedAt)}. Reason:{' '}
            {note.voided.reason}
          </p>
        )}
        <h1 className="mb-4 text-2xl font-semibold">Credit note</h1>
        <dl className="mb-6 flex flex-wrap gap-x-10 gap-y-2 text-sm">
          {facts.map(([label, value]) => (
            <div key={label} className="min-w-0">
              <dt className="text-muted-foreground">{label}</dt>
              <dd className="font-medium break-words">{value}</dd>
            </div>
          ))}
        </dl>
        <div className="mb-6 grid grid-cols-2 gap-6 text-sm">
          <Party label="From" party={note.seller} />
          <Party label="To" party={note.customer} />
        </div>
        <CreditAmounts amounts={note.amounts} />
        <div className="mt-8 text-right text-sm">
          <p className="break-words">For {note.seller.name}</p>
          <p className="mt-12 ml-auto w-fit border-t pt-1 text-muted-foreground">Authorised signature</p>
        </div>
      </article>
      <p className="mt-8 text-sm text-muted-foreground print:hidden">
        FinGuard does not guarantee that this document meets GST requirements. Ask an accountant before relying on it.
      </p>
      {business.role === 'OWNER' && !note.voided && <VoidCreditNote businessId={business.id} note={note} />}
    </>
  )
}

function VoidCreditNote({ businessId, note }: { businessId: string; note: CreditNote }) {
  const voidCredit = useVoidCredit(businessId, note.id)
  const [open, setOpen] = useState(false)
  const errors = formErrors(voidCredit.error)
  return (
    <section className="mt-10 max-w-md print:hidden">
      {!open ? (
        <Button variant="destructive" onClick={() => setOpen(true)}>
          Void this credit note
        </Button>
      ) : (
        <>
          <h2 className="mb-1 text-lg font-semibold">Void this credit note</h2>
          <p className="mb-4 text-sm text-muted-foreground">
            It stays with its number, marked as void, and its amount is owed again. This cannot be undone.
          </p>
          <SubmitForm
            submitLabel={`Void ${note.creditNoteNumber}`}
            pending={voidCredit.isPending}
            error={errors.form}
            onSubmit={(values) => voidCredit.mutate(values.reason ?? '')}
          >
            <TextAreaField label="Reason" name="reason" maxLength={500} error={errors.fields.reason} />
          </SubmitForm>
        </>
      )}
    </section>
  )
}
