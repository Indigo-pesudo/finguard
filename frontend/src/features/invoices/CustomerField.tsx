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
  const options = chosen && !found.some((contact) => contact.id === chosen.id) ? [chosen, ...found] : found
  return (
    <div className="grid gap-4 sm:grid-cols-2">
      <SelectField
        label="Customer"
        value={value}
        error={error ?? customers.error?.message}
        onChange={(event) => {
          const contact = found.find((item) => item.id === event.target.value)
          if (contact) setChosen(contact)
          onChange(event.target.value, contact)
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
        // Enter would save the invoice.
        onKeyDown={(event) => event.key === 'Enter' && event.preventDefault()}
      />
    </div>
  )
}
