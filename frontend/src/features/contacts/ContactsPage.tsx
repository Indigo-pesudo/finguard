import { Link, useLocation, useSearchParams } from 'react-router'
import { PageButtons } from '@/components/PageButtons'
import { QueryStatus } from '@/components/QueryStatus'
import { Button } from '@/components/ui/button'
import { useContacts } from '@/features/contacts/api'
import { contactType } from '@/features/contacts/contactType'
import { useCurrentBusiness } from '@/features/organizations/useCurrentBusiness'

const controlClass = 'h-9 rounded-lg border border-input bg-background px-3 text-sm'

export function ContactsPage() {
  const business = useCurrentBusiness()
  // Kept in the address, so going back from a contact returns to the same list.
  const [params, setParams] = useSearchParams()
  const location = useLocation()
  const search = params.get('search') ?? ''
  const type = params.get('type') ?? ''
  const archived = params.get('archived') === 'true'
  const page = Math.max(0, Number.parseInt(params.get('page') ?? '0', 10) || 0)
  const contacts = useContacts(business.id, { search, type, archived, page })

  /** Changing a filter starts again at the first page. */
  function change(changes: Record<string, string>) {
    const next = new URLSearchParams(params)
    next.delete('page')
    for (const [name, value] of Object.entries(changes)) {
      if (value) next.set(name, value)
      else next.delete(name)
    }
    setParams(next)
  }

  return (
    <>
      <div className="mb-6 flex flex-wrap items-center justify-between gap-4">
        <h1 className="text-2xl font-semibold">Contacts</h1>
        {business.role !== 'VIEWER' && (
          <div className="flex flex-wrap gap-x-4 gap-y-2 text-sm font-medium">
            <Link to="import" className="underline">
              Import contacts
            </Link>
            <Link to="new" className="underline">
              Add a contact
            </Link>
          </div>
        )}
      </div>
      <div className="mb-4 flex flex-wrap items-center gap-3">
        <form
          role="search"
          className="flex gap-2"
          onSubmit={(event) => {
            event.preventDefault()
            change({ search: String(new FormData(event.currentTarget).get('search')).trim() })
          }}
        >
          <input
            // Follows the address when going back.
            key={search}
            type="search"
            name="search"
            aria-label="Search by name"
            placeholder="Search by name"
            maxLength={200}
            defaultValue={search}
            className={controlClass}
          />
          <Button type="submit" variant="outline" size="lg">
            Search
          </Button>
        </form>
        <select
          aria-label="Type"
          className={controlClass}
          value={type}
          onChange={(event) => change({ type: event.target.value })}
        >
          <option value="">Customers and vendors</option>
          <option value="CUSTOMER">Customers</option>
          <option value="VENDOR">Vendors</option>
        </select>
        <label className="flex items-center gap-2 text-sm">
          <input
            type="checkbox"
            checked={archived}
            onChange={(event) => change({ archived: event.target.checked ? 'true' : '' })}
          />
          Show archived
        </label>
      </div>
      {!contacts.data ? (
        <QueryStatus error={contacts.error} onRetry={() => contacts.refetch()} />
      ) : (
        <>
          {contacts.data.contacts.length === 0 ? (
            <p className="text-sm text-muted-foreground">
              {search || type || archived || page > 0 ? 'No contacts match.' : 'No contacts yet.'}
            </p>
          ) : (
            <ul className="divide-y rounded-lg border">
              {contacts.data.contacts.map((contact) => (
                <li key={contact.id}>
                  <Link
                    to={contact.id}
                    state={{ list: location.search }}
                    className="flex flex-wrap items-center justify-between gap-x-4 px-4 py-3 text-sm hover:bg-muted"
                  >
                    <span className="min-w-0 font-medium break-words">{contact.name}</span>
                    <span className="text-muted-foreground">{contactType(contact)}</span>
                  </Link>
                </li>
              ))}
            </ul>
          )}
          {(page > 0 || contacts.data.hasMore) && (
            <PageButtons
              page={page}
              hasMore={contacts.data.hasMore && !contacts.isPlaceholderData}
              labels={['Previous', 'Next']}
              onChange={(next) => change({ page: next ? String(next) : '' })}
            />
          )}
        </>
      )}
    </>
  )
}
