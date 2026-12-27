import { useState } from 'react'
import { FormField, SelectField } from '@/components/FormField'
import { useContacts, type Contact } from '@/features/contacts/api'

type Props = {
  businessId: string
  value: string
  /** The saved customer, who may not be among the first search results. */
  saved?: { id: string; name: string }
  error?: string
  onChange: (id: string, contact?: Contact) => void
}

/** Lists the first customers, and narrows them down while typing. */
export function CustomerField({ businessId, value, saved, error, onChange }: Props) {
  const [search, setSearch] = useState('')
  const [chosen, setChosen] = useState(saved)
  const customers = useContacts(businessId, { search: search.trim(), type: 'CUSTOMER', archived: false, page: 0 })
  const found = customers.data?.contacts ?? []
  // The chosen and the saved customer always stay in the list, whatever the search finds.
  const kept = [chosen, saved].filter((item) => item !== undefined)
  const options = [...new Map([...kept, ...found].map((item) => [item.id, item])).values()]
  return (
    <div className="grid gap-4 sm:grid-cols-2">
      <SelectField
        label="Customer"
        value={value}
        error={error ?? customers.error?.message}
        onChange={(event) => {
          const id = event.target.value
          setChosen(options.find((item) => item.id === id))
          onChange(
            id,
            found.find((item) => item.id === id),
          )
        }}
      >
        <option value="" disabled>
          {customers.data ? (options.length > 0 ? 'Choose a customer' : 'No customers found') : 'Loading…'}
        </option>
        {options.map((contact) => (
          <option key={contact.id} value={contact.id}>
            {contact.name}
          </option>
        ))}
      </SelectField>
      <FormField
        label="Find a customer"
        type="search"
        maxLength={200}
        value={search}
        hint={customers.data?.hasMore ? 'Not all customers are listed. Type part of the name.' : undefined}
        onChange={(event) => setSearch(event.target.value)}
        // Enter would send the form around it.
        onKeyDown={(event) => event.key === 'Enter' && event.preventDefault()}
      />
    </div>
  )
}
