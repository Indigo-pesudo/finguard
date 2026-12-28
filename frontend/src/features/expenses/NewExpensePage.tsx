import { useState } from 'react'
import { useNavigate } from 'react-router'
import { useRecordExpense } from '@/features/expenses/api'
import { ExpenseForm } from '@/features/expenses/ExpenseForm'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'

export function NewExpensePage() {
  const business = useCurrentBusiness()
  const record = useRecordExpense(business.id)
  const navigate = useNavigate()
  // One key per form, so pressing the button again after a lost connection cannot record it twice.
  const [key] = useState(() => crypto.randomUUID())
  if (business.role === 'VIEWER') return <p>Your role does not allow this.</p>
  return (
    <>
      <h1 className="mb-6 text-2xl font-semibold">Record an expense</h1>
      <ExpenseForm
        businessId={business.id}
        submitLabel="Record expense"
        pending={record.isPending}
        error={record.error}
        onSubmit={(details) =>
          record.mutate(
            { key, details },
            { onSuccess: ({ id }) => navigate(`/businesses/${business.id}/expenses/${id}`, { replace: true }) },
          )
        }
      />
    </>
  )
}
