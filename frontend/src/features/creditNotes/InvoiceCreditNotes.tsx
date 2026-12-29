import { Link } from 'react-router'
import { QueryStatus } from '@/components/QueryStatus'
import { useCreditNotes } from '@/features/creditNotes/api'
import type { Invoice } from '@/features/invoices/api'
import type { Business } from '@/features/organizations/api'
import { formatDate } from '@/lib/dates'
import { formatMoney } from '@/lib/money'
import { cn } from '@/lib/utils'

/** Not printed, like the payments. A credit note is a document of its own. */
export function InvoiceCreditNotes({ business, invoice }: { business: Business; invoice: Invoice }) {
  const creditNotes = useCreditNotes(business.id, invoice.id)
  const canCredit = business.role !== 'VIEWER' && Number(invoice.balance?.outstanding ?? 0) > 0
  if (creditNotes.data?.length === 0 && !canCredit) return null
  return (
    <section aria-labelledby="credit-notes" className="mt-10 print:hidden">
      <h2 id="credit-notes" className="mb-2 text-lg font-semibold">
        Credit notes
      </h2>
      {canCredit && (
        <p className="mb-4 text-sm">
          For returned goods or a wrong price.{' '}
          <Link to={`/businesses/${business.id}/invoices/${invoice.id}/credit`} className="font-medium underline">
            Issue a credit note
          </Link>
        </p>
      )}
      {!creditNotes.data ? (
        <QueryStatus error={creditNotes.error} onRetry={() => creditNotes.refetch()} />
      ) : (
        creditNotes.data.length > 0 && (
          <ul className="divide-y rounded-lg border">
            {creditNotes.data.map((note) => (
              <li key={note.id}>
                <Link
                  to={`/businesses/${business.id}/credit-notes/${note.id}`}
                  className="flex flex-wrap items-center justify-between gap-x-4 px-4 py-3 text-sm hover:bg-muted"
                >
                  <span className="min-w-0 break-words">
                    <span className="block font-medium">{note.creditNoteNumber}</span>
                    <span className="text-muted-foreground">
                      {[note.voided && 'Void', formatDate(note.creditDate), note.reason].filter(Boolean).join(' · ')}
                    </span>
                  </span>
                  <span className={cn('font-medium', note.voided && 'line-through')}>
                    {formatMoney(note.amounts.total)}
                  </span>
                </Link>
              </li>
            ))}
          </ul>
        )
      )}
    </section>
  )
}
