import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { FormField } from '@/components/FormField'
import { QueryStatus } from '@/components/QueryStatus'
import { SubmitForm } from '@/components/SubmitForm'
import { useInvoice } from '@/features/invoices/api'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { useRecordTds } from '@/features/tds/api'
import { TdsField } from '@/features/tds/TdsField'
import { todayInIndia } from '@/lib/dates'
import { formErrors } from '@/lib/formErrors'
import { formatMoney } from '@/lib/money'

export function NewTdsPage() {
  const business = useCurrentBusiness()
  const { invoiceId = '' } = useParams()
  const invoicePage = `/businesses/${business.id}/invoices/${invoiceId}`
  return (
    <>
      <Link to={invoicePage} className="mb-4 inline-block text-sm underline">
        Back to the invoice
      </Link>
      <h1 className="mb-2 text-2xl font-semibold">Record TDS</h1>
      {business.role === 'VIEWER' ? (
        <p>Your role does not allow this.</p>
      ) : (
        <TdsForm businessId={business.id} invoiceId={invoiceId} invoicePage={invoicePage} />
      )}
    </>
  )
}

function TdsForm({ businessId, invoiceId, invoicePage }: Record<'businessId' | 'invoiceId' | 'invoicePage', string>) {
  const invoice = useInvoice(businessId, invoiceId)
  const record = useRecordTds(businessId, invoiceId)
  // One key per form, so pressing the button again after a lost connection cannot record it twice.
  const [key] = useState(() => crypto.randomUUID())
  const navigate = useNavigate()
  const { form, fields } = formErrors(record.error)
  if (!invoice.data) return <QueryStatus error={invoice.error} onRetry={() => invoice.refetch()} />
  const { issued, balance, customerName, totalBeforeTax } = invoice.data
  if (!issued || !balance) return <p>TDS can only be recorded on an issued invoice.</p>
  return (
    <div className="max-w-md">
      <p className="mb-2 text-sm">
        {issued.invoiceNumber} · {customerName} · {formatMoney(balance.outstanding)} still owed
      </p>
      <p className="mb-6 text-sm text-muted-foreground">
        For tax that the customer deducted from a payment you already recorded. FinGuard does not calculate it, so enter
        what the customer or your tax records show.
      </p>
      <SubmitForm
        submitLabel="Record TDS"
        pending={record.isPending}
        error={form}
        onSubmit={(values) =>
          record.mutate(
            { key, details: { amount: values.amount ?? '', deductedOn: values.deductedOn ?? '' } },
            { onSuccess: () => navigate(invoicePage, { replace: true }) },
          )
        }
      >
        <TdsField label="TDS deducted in ₹" name="amount" beforeTax={totalBeforeTax} error={fields.amount} />
        <FormField
          label="Date"
          name="deductedOn"
          type="date"
          defaultValue={todayInIndia()}
          hint="It decides the financial year in the yearly totals."
          error={fields.deductedOn}
        />
      </SubmitForm>
    </div>
  )
}
