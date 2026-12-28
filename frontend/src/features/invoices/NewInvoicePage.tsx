import { Link, useNavigate } from 'react-router'
import { QueryStatus } from '@/components/QueryStatus'
import { useCreateInvoice } from '@/features/invoices/api'
import { InvoiceForm } from '@/features/invoices/InvoiceForm'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { useTaxRates } from '@/features/taxRates/api'

export function NewInvoicePage() {
  const business = useCurrentBusiness()
  const taxRates = useTaxRates(business.id)
  const create = useCreateInvoice(business.id)
  const navigate = useNavigate()
  if (business.role === 'VIEWER') return <p>Your role does not allow this.</p>
  if (!taxRates.data) return <QueryStatus error={taxRates.error} onRetry={() => taxRates.refetch()} />
  const needsRate = business.gstStatus === 'REGULAR' && taxRates.data.every((rate) => rate.retired)
  return (
    <>
      <h1 className="mb-6 text-2xl font-semibold">Create an invoice</h1>
      {needsRate && (
        <p className="mb-6 text-sm">
          Every line needs a tax rate, and this business has none.{' '}
          {business.role === 'OWNER' ? (
            <Link to={`/businesses/${business.id}/tax-rates`} className="underline">
              Add a tax rate
            </Link>
          ) : (
            'Ask an Owner to add one.'
          )}
        </p>
      )}
      <InvoiceForm
        business={business}
        taxRates={taxRates.data}
        onSave={async (details) => {
          const invoice = await create.mutateAsync(details)
          await navigate(`/businesses/${business.id}/invoices/${invoice.id}`, { replace: true })
        }}
      />
    </>
  )
}
