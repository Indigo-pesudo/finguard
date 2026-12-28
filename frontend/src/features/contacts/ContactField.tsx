import { useState } from 'react'
import { FormField, SelectField } from '@/components/FormField'
import { useContacts, type Contact } from '@/features/contacts/api'

type Props = {
  businessId: string
  type: 'CUSTOMER' | 'VENDOR'
  value: string
  /** Offers "None" as a choice. */
  optional?: boolean
  /** The saved contact, who may not be among the first search results. */
  saved?: { id: string; name: string }
  error?: string
  onChange: (id: string, contact?: Contact) => void
}

/** Lists the first customers or vendors, and narrows them down while typing. */
export function ContactField({ businessId, type, value, optional = false, saved, error, onChange }: Props) {
  const [search, setSearch] = useState('')
  const [chosen, setChosen] = useState(saved)
  const contacts = useContacts(businessId, { search: search.trim(), type, archived: false, page: 0 })
  const noun = type === 'CUSTOMER' ? 'customer' : 'vendor'
  const label = type === 'CUSTOMER' ? 'Customer' : 'Vendor'
  const found = contacts.data?.contacts ?? []
  // The chosen and the saved contact always stay in the list, whatever the search finds.
  const kept = [chosen, saved].filter((item) => item !== undefined)
  const options = [...new Map([...kept, ...found].map((item) => [item.id, item])).values()]
  return (
    <div className="grid gap-4 sm:grid-cols-2">
      <SelectField
        label={optional ? `${label} (optional)` : label}
        value={value}
        error={error ?? contacts.error?.message}
        onChange={(event) => {
          const id = event.target.value
          setChosen(options.find((item) => item.id === id))
          onChange(
            id,
            found.find((item) => item.id === id),
          )
        }}
      >
        {optional ? (
          <option value="">None</option>
        ) : (
          <option value="" disabled>
            {contacts.data ? (options.length > 0 ? `Choose a ${noun}` : `No ${noun}s found`) : 'Loading…'}
          </option>
        )}
        {options.map((contact) => (
          <option key={contact.id} value={contact.id}>
            {contact.name}
          </option>
        ))}
      </SelectField>
      <FormField
        label={`Find a ${noun}`}
        type="search"
        maxLength={200}
        value={search}
        hint={contacts.data?.hasMore ? `Not all ${noun}s are listed. Type part of the name.` : undefined}
        onChange={(event) => setSearch(event.target.value)}
        // Enter would send the form around it.
        onKeyDown={(event) => event.key === 'Enter' && event.preventDefault()}
      />
    </div>
  )
}
