import { useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router'
import { FormField } from '@/components/FormField'
import { QueryStatus } from '@/components/QueryStatus'
import { Button } from '@/components/ui/button'
import { ContactField } from '@/features/contacts/ContactField'
import { useInvoice, useInvoices } from '@/features/invoices/api'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { PaymentForm } from '@/features/payments/PaymentForm'
import { TdsField } from '@/features/tds/TdsField'
import { formatDate } from '@/lib/dates'
import { formatMoney } from '@/lib/money'

/** With "?invoice=" in the address, the payment is for that invoice only. */
export function NewPaymentPage() {
  const business = useCurrentBusiness()
  const [params] = useSearchParams()
  const invoiceId = params.get('invoice')
  if (business.role === 'VIEWER') return <p>Your role does not allow this.</p>
  return (
    <>
      <h1 className="mb-6 text-2xl font-semibold">Record a payment</h1>
      {invoiceId ? (
        <OneInvoice businessId={business.id} invoiceId={invoiceId} />
      ) : (
        <SeveralInvoices businessId={business.id} />
      )}
    </>
  )
}

function OneInvoice({ businessId, invoiceId }: { businessId: string; invoiceId: string }) {
  const invoice = useInvoice(businessId, invoiceId)
  const navigate = useNavigate()
  if (!invoice.data) return <QueryStatus error={invoice.error} onRetry={() => invoice.refetch()} />
  const { issued, balance, customerName, customerId, totalBeforeTax } = invoice.data
  if (!issued || !balance) return <p>Only issued invoices can be paid.</p>
  return (
    <>
      <p className="mb-6 text-sm">
        {issued.invoiceNumber} · {customerName} · {formatMoney(balance.outstanding)} still owed
      </p>
      <PaymentForm
        businessId={businessId}
        customerId={customerId}
        initialAmount={balance.outstanding}
        singleInvoice={{ beforeTax: totalBeforeTax }}
        allocations={(amount, tds) => [{ invoiceId, amount, tds }]}
        onRecorded={() => navigate(`/businesses/${businessId}/invoices/${invoiceId}`, { replace: true })}
      />
    </>
  )
}

function SeveralInvoices({ businessId }: { businessId: string }) {
  const [customerId, setCustomerId] = useState('')
  return (
    <div className="space-y-6">
      <ContactField businessId={businessId} type="CUSTOMER" value={customerId} onChange={setCustomerId} />
      {customerId && <SplitPayment key={customerId} businessId={businessId} customerId={customerId} />}
    </div>
  )
}

function SplitPayment({ businessId, customerId }: { businessId: string; customerId: string }) {
  const open = useInvoices(businessId, 'OUTSTANDING', 0, customerId)
  const [amounts, setAmounts] = useState<Record<string, string>>({})
  const [tds, setTds] = useState<Record<string, string>>({})
  // The backend names errors by position, so this remembers which invoices were sent.
  const [sent, setSent] = useState<string[]>([])
  const navigate = useNavigate()
  if (!open.data) return <QueryStatus error={open.error} onRetry={() => open.refetch()} />
  const { invoices, hasMore } = open.data
  if (invoices.length === 0) return <p className="text-sm text-muted-foreground">This customer owes nothing.</p>
  return (
    <PaymentForm
      businessId={businessId}
      customerId={customerId}
      allocations={() => {
        const split = invoices
          .map(({ id }) => ({ invoiceId: id, amount: (amounts[id] ?? '').trim(), tds: tds[id]?.trim() || null }))
          .filter((item) => item.amount !== '' || item.tds)
        setSent(split.map((item) => item.invoiceId))
        return split
      }}
      onRecorded={(payment) => navigate(`/businesses/${businessId}/payments/${payment.id}`, { replace: true })}
    >
      {(errors) => (
        <fieldset>
          <legend className="mb-2 text-sm font-medium">How much of it pays each invoice?</legend>
          {hasMore && (
            <p className="mb-2 text-sm text-muted-foreground">
              Only the newest invoices are listed. To pay an older one, open that invoice.
            </p>
          )}
          <ul className="divide-y rounded-lg border">
            {invoices.map((invoice) => {
              const position = sent.indexOf(invoice.id)
              const owed = invoice.balance?.outstanding ?? ''
              return (
                <li key={invoice.id} className="flex flex-wrap items-start justify-between gap-4 px-4 py-3 text-sm">
                  <div>
                    <div className="font-medium">{invoice.invoiceNumber}</div>
                    <div className="text-muted-foreground">
                      {formatMoney(owed)} still owed, due {formatDate(invoice.dueDate)}
                    </div>
                  </div>
                  <div className="flex flex-wrap items-start gap-4">
                    <div className="flex items-end gap-2">
                      <FormField
                        label={`₹ for ${invoice.invoiceNumber}`}
                        inputMode="decimal"
                        value={amounts[invoice.id] ?? ''}
                        onChange={(event) => setAmounts({ ...amounts, [invoice.id]: event.target.value })}
                        error={errors[`allocations[${position}].amount`] ?? errors[`allocations[${position}].invoiceId`]}
                      />
                      <Button
                        variant="outline"
                        size="lg"
                        aria-label={`Pay all of ${invoice.invoiceNumber}`}
                        onClick={() => setAmounts({ ...amounts, [invoice.id]: owed })}
                      >
                        All
                      </Button>
                    </div>
                    <TdsField
                      label={`TDS on ${invoice.invoiceNumber} (optional)`}
                      beforeTax={invoice.totalBeforeTax}
                      onValue={(value) => setTds({ ...tds, [invoice.id]: value })}
                      error={errors[`allocations[${position}].tds`]}
                    />
                  </div>
                </li>
              )
            })}
          </ul>
        </fieldset>
      )}
    </PaymentForm>
  )
}
