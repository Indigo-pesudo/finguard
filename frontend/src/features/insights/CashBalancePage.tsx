import { useState } from 'react'
import { Link } from 'react-router'
import { FormField } from '@/components/FormField'
import { PageButtons } from '@/components/PageButtons'
import { QueryStatus } from '@/components/QueryStatus'
import { SubmitForm } from '@/components/SubmitForm'
import { useCashBalances, useEnterCashBalance } from '@/features/insights/api'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'
import { formatDate, formatMoment, todayInIndia } from '@/lib/dates'
import { formErrors } from '@/lib/formErrors'
import { formatMoney } from '@/lib/money'

export function CashBalancePage() {
  const business = useCurrentBusiness()
  const [page, setPage] = useState(0)
  const balances = useCashBalances(business.id, page)
  return (
    <>
      <Link to={`/businesses/${business.id}/forecast`} className="mb-4 inline-block text-sm underline">
        Back to the forecast
      </Link>
      <h1 className="mb-2 text-2xl font-semibold">Cash balance</h1>
      <p className="mb-6 max-w-2xl text-sm text-muted-foreground">
        What the business had in its bank accounts and in cash at the end of a day. The forecast starts from it, and adds
        what was received and paid on later days.
      </p>
      {business.role !== 'VIEWER' && <EnterBalance businessId={business.id} onSaved={() => setPage(0)} />}
      <h2 className="mt-10 mb-1 text-lg font-semibold">Entered balances</h2>
      <p className="mb-3 text-sm text-muted-foreground">
        The one entered last counts. To correct a mistake, enter the balance again.
      </p>
      {!balances.data ? (
        <QueryStatus error={balances.error} onRetry={() => balances.refetch()} />
      ) : (
        <>
          {balances.data.balances.length === 0 ? (
            <p className="text-sm">{page > 0 ? 'No more balances.' : 'No balances yet.'}</p>
          ) : (
            <ul className="divide-y rounded-lg border">
              {balances.data.balances.map((balance, index) => (
                <li key={balance.id} className="flex flex-wrap items-center justify-between gap-x-4 px-4 py-3 text-sm">
                  <span>
                    <span className="font-medium">{formatDate(balance.balanceOn)}</span>
                    {page === 0 && index === 0 && ' (counts now)'}
                    <span className="block text-muted-foreground">Entered {formatMoment(balance.enteredAt)}</span>
                  </span>
                  <span className="font-medium">{formatMoney(balance.amount)}</span>
                </li>
              ))}
            </ul>
          )}
          {(page > 0 || balances.data.hasMore) && (
            <PageButtons
              page={page}
              hasMore={balances.data.hasMore && !balances.isPlaceholderData}
              labels={['Newer', 'Older']}
              onChange={setPage}
            />
          )}
        </>
      )}
    </>
  )
}

function EnterBalance({ businessId, onSaved }: { businessId: string; onSaved: () => void }) {
  const enter = useEnterCashBalance(businessId)
  const { form, fields } = formErrors(enter.error)
  return (
    <SubmitForm
      className="max-w-xl"
      submitLabel="Save balance"
      pending={enter.isPending}
      error={form}
      onSubmit={(values, element) =>
        enter.mutate(
          { balanceOn: values.balanceOn ?? '', amount: values.amount ?? '' },
          {
            onSuccess: () => {
              element.reset()
              onSaved()
            },
          },
        )
      }
    >
      <div className="grid gap-4 sm:grid-cols-2">
        <FormField
          label="At the end of"
          name="balanceOn"
          type="date"
          defaultValue={todayInIndia()}
          error={fields.balanceOn}
        />
        <FormField
          label="Balance in ₹"
          name="amount"
          inputMode="text"
          hint="All accounts together. Use a minus sign for an overdraft."
          error={fields.amount}
        />
      </div>
    </SubmitForm>
  )
}
