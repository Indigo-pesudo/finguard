import { useNavigate } from 'react-router'
import { useCreateBusiness } from '@/features/organizations/api'
import { BusinessForm } from '@/features/organizations/BusinessForm'

export function NewBusinessPage() {
  const create = useCreateBusiness()
  const navigate = useNavigate()
  return (
    <>
      <h1 className="mb-6 text-2xl font-semibold">Add a business</h1>
      <BusinessForm
        submitLabel="Add business"
        pending={create.isPending}
        error={create.error}
        onSubmit={(details) =>
          create.mutate(details, { onSuccess: (business) => navigate(`/businesses/${business.id}`) })
        }
      />
    </>
  )
}
