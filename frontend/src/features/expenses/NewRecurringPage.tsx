import { useNavigate } from 'react-router'
import { useCreateRecurringExpense } from '@/features/expenses/api'
import { RecurringForm } from '@/features/expenses/RecurringForm'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'

export function NewRecurringPage() {
  const business = useCurrentBusiness()
  const create = useCreateRecurringExpense(business.id)
  const navigate = useNavigate()
  if (business.role === 'VIEWER') return <p>Your role does not allow this.</p>
  return (
    <>
      <h1 className="mb-6 text-2xl font-semibold">Add a recurring expense</h1>
      <RecurringForm
        businessId={business.id}
        submitLabel="Add recurring expense"
        pending={create.isPending}
        error={create.error}
        onSubmit={(details) =>
          create.mutate(details, {
            onSuccess: ({ id }) => navigate(`/businesses/${business.id}/expenses/recurring/${id}`, { replace: true }),
          })
        }
      />
    </>
  )
}
