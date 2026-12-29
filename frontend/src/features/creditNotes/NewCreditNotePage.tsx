import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { FormField, TextAreaField } from '@/components/FormField'
import { QueryStatus } from '@/components/QueryStatus'
import { SubmitForm } from '@/components/SubmitForm'
import { Button } from '@/components/ui/button'
import {
  useCreditable,
  useIssueCredit,
  usePreviewCredit,
  type CreditNote,
  type CreditNoteDetails,
  type CreditPreview,
} from '@/features/creditNotes/api'
import { CreditAmounts } from '@/features/creditNotes/CreditAmounts'
import { useInvoice } from '@/features/invoices/api'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { todayInIndia } from '@/lib/dates'
import { formErrors } from '@/lib/formErrors'
import { formatMoney } from '@/lib/money'

export function NewCreditNotePage() {
  const business = useCurrentBusiness()
  return business.role === 'VIEWER' ? <p>Your role does not allow this.</p> : <LoadedForm businessId={business.id} />
}

function LoadedForm({ businessId }: { businessId: string }) {
  const { invoiceId = '' } = useParams()
  const invoice = useInvoice(businessId, invoiceId)
  const creditable = useCreditable(businessId, invoiceId)
  const invoicePage = `/businesses/${businessId}/invoices/${invoiceId}`
  const error = invoice.error ?? creditable.error
  return (
    <>
      <Link to={invoicePage} className="mb-4 inline-block text-sm underline">
        Back to the invoice
      </Link>
      <h1 className="mb-2 text-2xl font-semibold">Issue a credit note</h1>
      {!invoice.data || !creditable.data ? (
        <QueryStatus
          error={error}
          onRetry={() => {
            void invoice.refetch()
            void creditable.refetch()
          }}
        />
      ) : !creditable.data.everything || Number(creditable.data.outstanding) === 0 ? (
        <p>Nothing is owed on this invoice any more, so it cannot be credited.</p>
      ) : (
        <>
          <p className="mb-6 text-sm">
            {invoice.data.issued?.invoiceNumber} · {invoice.data.customerName} ·{' '}
            {formatMoney(creditable.data.outstanding)} still owed
          </p>
          <CreditForm
            businessId={businessId}
            invoiceId={invoiceId}
            customerName={invoice.data.customerName}
            left={creditable.data.everything}
            invoicePage={invoicePage}
          />
        </>
      )}
    </>
  )
}

type FormProps = {
  businessId: string
  invoiceId: string
  customerName: string
  left: CreditNote['amounts']
  invoicePage: string
}

/** Two steps: check the amounts, then issue exactly what was checked. Any change starts again. */
function CreditForm({ businessId, invoiceId, customerName, left, invoicePage }: FormProps) {
  const [amounts, setAmounts] = useState<Record<number, string>>({})
  // The backend names errors by position, so this remembers which lines were sent.
  const [sent, setSent] = useState<number[]>([])
  const [checked, setChecked] = useState<{ details: CreditNoteDetails; preview: CreditPreview } | null>(null)
  // One key per form, so pressing the button again after a lost connection cannot issue it twice.
  const [key] = useState(() => crypto.randomUUID())
  const preview = usePreviewCredit(businessId, invoiceId)
  const issue = useIssueCredit(businessId, invoiceId)
  const navigate = useNavigate()
  const { form, fields } = formErrors(preview.error ?? issue.error)
  const startAgain = () => {
    setChecked(null)
    issue.reset()
  }
  return (
    // Changes in any field arrive here.
    <div className="max-w-3xl" onChange={startAgain}>
      <SubmitForm
        submitLabel="Check the amounts"
        pending={preview.isPending}
        error={checked ? undefined : (form ?? fields.lines)}
        onSubmit={(values) => {
          startAgain()
          const lines = left.lines
            .map(({ lineNumber }) => ({ lineNumber, amount: (amounts[lineNumber] ?? '').trim() }))
            .filter((line) => line.amount !== '')
          setSent(lines.map((line) => line.lineNumber))
          const details = { creditDate: values.creditDate ?? '', reason: values.reason ?? '', lines, total: null }
          preview.mutate(details, {
            onSuccess: (result) =>
              setChecked({ details: { ...details, total: result.amounts.total }, preview: result }),
          })
        }}
      >
        <fieldset>
          <legend className="mb-2 text-sm font-medium">How much of each line, before tax?</legend>
          <ul className="divide-y rounded-lg border">
            {left.lines.map((line) => {
              const position = sent.indexOf(line.lineNumber)
              return (
                <li key={line.lineNumber} className="flex flex-wrap items-start justify-between gap-4 px-4 py-3 text-sm">
                  <div className="min-w-0">
                    <div className="font-medium break-words">{line.description}</div>
                    <div className="text-muted-foreground">
                      {formatMoney(line.amount)} left{line.taxRateName && `, ${line.taxRateName} is added`}
                    </div>
                  </div>
                  <FormField
                    label={`₹ for line ${line.lineNumber}`}
                    inputMode="decimal"
                    value={amounts[line.lineNumber] ?? ''}
                    onChange={(event) => setAmounts({ ...amounts, [line.lineNumber]: event.target.value })}
                    error={fields[`lines[${position}].amount`] ?? fields[`lines[${position}].lineNumber`]}
                  />
                </li>
              )
            })}
          </ul>
        </fieldset>
        <Button
          variant="outline"
          onClick={() => {
            startAgain()
            setAmounts(Object.fromEntries(left.lines.map((line) => [line.lineNumber, line.amount])))
          }}
        >
          Credit everything left
        </Button>
        <div className="max-w-md space-y-4">
          <FormField
            label="Date"
            name="creditDate"
            type="date"
            defaultValue={todayInIndia()}
            error={fields.creditDate}
          />
          <TextAreaField
            label="Reason"
            name="reason"
            maxLength={500}
            hint="Printed on the credit note, for example: 2 chairs returned."
            error={fields.reason}
          />
        </div>
      </SubmitForm>
      {checked && (
        <section aria-labelledby="checked" className="mt-10">
          <h2 id="checked" className="mb-2 text-lg font-semibold">
            Check before issuing
          </h2>
          <CreditAmounts amounts={checked.preview.amounts} />
          <p className="mt-4 text-sm">
            After this, {formatMoney(checked.preview.outstandingAfter)} is still owed. The invoice itself does not change.
          </p>
          <p className="mt-2 text-sm text-muted-foreground">
            GST law has deadlines and conditions for credit notes. FinGuard does not check them, so ask an accountant.
          </p>
          {issue.error && (
            <p role="alert" className="mt-3 text-sm text-destructive">
              {[form, ...Object.values(fields)].filter(Boolean).join(' ')}
            </p>
          )}
          <Button
            size="lg"
            className="mt-4"
            disabled={issue.isPending}
            onClick={() => {
              const total = formatMoney(checked.preview.amounts.total)
              if (
                window.confirm(
                  `Issue a credit note to ${customerName} for ${total}? It gets a number and can no longer be changed.`,
                )
              ) {
                issue.mutate(
                  { key, details: checked.details },
                  { onSuccess: () => navigate(invoicePage, { replace: true }) },
                )
              }
            }}
          >
            Issue credit note
          </Button>
        </section>
      )}
    </div>
  )
}
