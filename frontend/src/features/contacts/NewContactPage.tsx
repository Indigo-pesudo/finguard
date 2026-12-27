import { useNavigate } from 'react-router'
import { useCreateContact } from '@/features/contacts/api'
import { ContactForm } from '@/features/contacts/ContactForm'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'

export function NewContactPage() {
  const business = useCurrentBusiness()
  const create = useCreateContact(business.id)
  const navigate = useNavigate()
  if (business.role === 'VIEWER') return <p>Your role does not allow this.</p>
  return (
    <>
      <h1 className="mb-6 text-2xl font-semibold">Add a contact</h1>
      <ContactForm
        submitLabel="Add contact"
        pending={create.isPending}
        error={create.error}
        onSubmit={(details) =>
          create.mutate(details, {
            onSuccess: (contact) => navigate(`/businesses/${business.id}/contacts/${contact.id}`, { replace: true }),
          })
        }
      />
    </>
  )
}
