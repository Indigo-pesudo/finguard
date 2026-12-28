import { useState } from 'react'
import { Link, useLocation, useParams } from 'react-router'
import { QueryStatus } from '@/components/QueryStatus'
import { Button } from '@/components/ui/button'
import { useArchiveContact, useContact, useUpdateContact, type Contact } from '@/features/contacts/api'
import { ContactForm } from '@/features/contacts/ContactForm'
import { contactType } from '@/features/contacts/contactType'
import { useStates } from '@/features/organizations/api'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'

export function ContactPage() {
  const business = useCurrentBusiness()
  const { contactId = '' } = useParams()
  const contact = useContact(business.id, contactId)
  const archive = useArchiveContact(business.id, contactId)
  const location = useLocation()
  // The filters of the list this page was opened from.
  const list: string = location.state?.list ?? ''
  const canEdit = business.role !== 'VIEWER'
  return (
    <>
      <Link to={`/businesses/${business.id}/contacts${list}`} className="text-sm underline">
        All contacts
      </Link>
      {!contact.data ? (
        <div className="mt-4">
          <QueryStatus error={contact.error} onRetry={() => contact.refetch()} />
        </div>
      ) : (
        <>
          <h1 className="mt-4 mb-6 text-2xl font-semibold break-words">{contact.data.name}</h1>
          {contact.data.archived && (
            <p className="mb-6 text-sm text-muted-foreground">
              This contact is archived{canEdit && '. Restore it to make changes'}.
            </p>
          )}
          {canEdit && !contact.data.archived ? (
            <EditContact key={contactId} businessId={business.id} contact={contact.data} />
          ) : (
            <ReadContact contact={contact.data} />
          )}
          {canEdit && (
            <div className="mt-10">
              {archive.error && (
                <p role="alert" className="mb-2 text-sm text-destructive">
                  {archive.error.message}
                </p>
              )}
              <Button
                variant="outline"
                disabled={archive.isPending}
                onClick={() => archive.mutate(contact.data.archived ? 'restore' : 'archive')}
              >
                {contact.data.archived ? 'Restore contact' : 'Archive contact'}
              </Button>
            </div>
          )}
        </>
      )}
    </>
  )
}

function EditContact({ businessId, contact }: { businessId: string; contact: Contact }) {
  // What this form started from, as in the business details form: a background refresh must not
  // replace it, so the backend can report a conflict instead of losing an edit.
  const [original, setOriginal] = useState(contact)
  const update = useUpdateContact(businessId, contact.id)
  return (
    <>
      <ContactForm
        key={original.version}
        initial={original}
        submitLabel="Save changes"
        pending={update.isPending}
        error={update.error}
        onSubmit={(details) => update.mutate({ version: original.version, details }, { onSuccess: setOriginal })}
      />
      {update.isSuccess && (
        <p role="status" className="mt-4 text-sm">
          Saved.
        </p>
      )}
    </>
  )
}

function ReadContact({ contact }: { contact: Contact }) {
  const states = useStates()
  const rows = [
    ['Type', contactType(contact)],
    ['State', states.data?.find((state) => state.code === contact.stateCode)?.name ?? contact.stateCode],
    ['GSTIN', contact.gstin ?? 'None'],
    ['Address', contact.address ?? 'None'],
  ]
  return (
    <dl className="grid max-w-lg grid-cols-[auto_1fr] gap-x-8 gap-y-3 text-sm">
      {rows.map(([label, value]) => (
        <div key={label} className="contents">
          <dt className="text-muted-foreground">{label}</dt>
          <dd className="break-words whitespace-pre-line">{value}</dd>
        </div>
      ))}
    </dl>
  )
}
